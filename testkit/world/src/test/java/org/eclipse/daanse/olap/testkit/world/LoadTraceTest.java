/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.world.LoadAssert.assertThatLoading;

import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.Invalidation;
import org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class LoadTraceTest {

    private static final String CITIES = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1"
            + " FROM [Sales]";

    private final World world = Shop.world().tracing();

    @AfterEach
    void close() {
        world.close();
    }

    @Test
    void aFetchIsWrittenDownWithItsMeasuresLevelsFilterAndCells() {
        LoadTrace.Load load = world.trace().during(() -> world.run(CITIES));
        assertThat(load.fetches()).singleElement().satisfies(fetch -> {
            assertThat(fetch.measures()).containsExactly("Amount");
            assertThat(fetch.levels()).containsExactly("[Store].[Store].[City]");
            assertThat(fetch.filter()).isEqualTo("[Store].[Store] in [DE.Berlin, DE.Jena, FR.Paris]");
            assertThat(fetch.delivered()).isEqualTo(3);
        });
        assertThat(load.cacheMisses()).isEqualTo(3);
        assertThat(load.describe()).contains("#1 Amount by [Store].[Store].[City]", "3 cells", "misses=3");
    }

    @Test
    void theLoadingOfARunIsCheckedAndASecondRunComesFromTheCache() {
        assertThatLoading(world, CITIES)
                .tookFetches(1)
                .fetchedMeasures("Amount")
                .fetchGroupedBy(1, "[Store].[Store].[City]")
                .fetchFilteredBy(1, "[Store].[Store] in [DE.Berlin, DE.Jena, FR.Paris]")
                .deliveredCells(3)
                .servedFromCacheOnSecondRun();
        MdxAssert.that(world, CITIES).loading().fetchedNothing().hitTheCellCache().result().values(10, 20, 40);
    }

    @Test
    void aFilterThatDoesNotMatchNamesBothSides() {
        try (World fresh = Shop.world().tracing()) {
            assertThatThrownBy(() -> assertThatLoading(fresh, CITIES).fetchFilteredBy(1, "all"))
                    .isInstanceOf(AssertionFailedError.class)
                    .hasMessageContainingAll("expected fetch 1 filtered by all, it was [Store].[Store] in "
                            + "[DE.Berlin, DE.Jena, FR.Paris]", CITIES);
        }
    }

    @Test
    void aWrongLoadingShowsEveryFetch() {
        String doubled = CITIES.replace("Amount", "Double");
        assertThatThrownBy(() -> assertThatLoading(world, doubled).fetchedMeasures("Double"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContainingAll("expected the measures [Double] to be fetched, they were [Amount]",
                        "#1 Amount by [Store].[Store].[City]", doubled);
        assertThatThrownBy(() -> assertThatLoading(world, CITIES).tookFetches(2))
                .hasMessageContainingAll("expected 2 fetches, the run made 0", "no fetch", "hits=3");
        assertThatThrownBy(() -> assertThatLoading(world, CITIES).fetchGroupedBy(1, "[Store].[Store].[City]"))
                .hasMessageContaining("no fetch 1");
    }

    @Test
    void withoutACellCacheTheSecondRunFetchesAgain() {
        try (World uncached = Shop.world().tracing().capabilities(new ProviderCapabilities() {
            @Override
            public boolean managesOwnCellCache() {
                return true;
            }
        })) {
            assertThatThrownBy(() -> assertThatLoading(uncached, CITIES).servedFromCacheOnSecondRun())
                    .hasMessageContaining("expected 0 fetches, the run made 1");
            assertThatThrownBy(() -> assertThatLoading(uncached, CITIES).hitTheCellCache())
                    .hasMessageContaining("expected cells from the cell cache, there were -1 hits");
        }
    }

    /** Passes the cells of the store on and keeps the invalidation the runtime binds it with. */
    static final class Listening implements CellSource, Invalidation.Aware {

        private final CellSource cells;
        private Invalidation invalidation;

        Listening(CellSource cells) {
            this.cells = cells;
        }

        @Override
        public void fetch(CellQuery query, QueryContext context, CellSink sink) {
            cells.fetch(query, context, sink);
        }

        @Override
        public void bind(Invalidation value) {
            this.invalidation = value;
        }
    }

    @Test
    void aTracedWorldIsBoundItselfAndBindsTheSourceAroundWhichItLies() {
        try (World listened = Shop.world().tracing().cellsThrough(Listening::new)) {
            listened.run(CITIES);
            listened.store().fact("Sales").at("Store", "DE", "Jena").value("Amount", 100).add();

            MdxAssert.that(listened, CITIES).result().cell("Jena", "Amount").hasValue(20);

            listened.trace().invalidation().cellsChanged(new CubeRef("Sales"), new CellFilter.All());

            MdxAssert.that(listened, CITIES).result().cell("Jena", "Amount").hasValue(120);
            assertThat(listened.cellSource(Listening.class).invalidation)
                    .isSameAs(listened.trace().invalidation());
        }
    }

    @Test
    void onlyATracedWorldHasATrace() {
        try (World plain = Shop.world()) {
            assertThatIllegalStateException().isThrownBy(plain::trace).withMessageContaining("tracing()");
        }
        assertThat(world.trace().fetches()).isEmpty();
    }
}
