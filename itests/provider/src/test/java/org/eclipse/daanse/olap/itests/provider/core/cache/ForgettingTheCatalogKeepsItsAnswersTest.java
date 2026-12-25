/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.provider.core.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Forgetting what is cached about the catalog leaves its answers as they were.
 *
 * <pre>
 * Geo    Amount    Counted = Count of the cities with an amount
 * A           1    Summed  = Sum over those cities
 * B           2
 * C           4
 * </pre>
 *
 * The two worked-out measures are the ones that would show a half-forgotten catalog: they walk the members
 * and read cells while they do it. Asked before and after the forgetting, they have to read the same.
 *
 * <p>A catalog of this art is given in code and read from nowhere, so it is named for as long as its
 * context lives -- clearing forgets its members and its cells, not the catalog itself.
 */
class ForgettingTheCatalogKeepsItsAnswersTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .measure("Amount")
                    .calculatedMember("Counted",
                            "Count(Filter([Geo].[Geo].[Country].Members, [Measures].[Amount] > 0))")
                    .calculatedMember("Summed",
                            "Sum(Filter([Geo].[Geo].[Country].Members, [Measures].[Amount] > 0), "
                                    + "[Measures].[Amount])"))
            .build();

    private static World world() {
        return World.of(CATALOG, store -> store
                .fact("Sales").at("Geo", "A").value("Amount", 1).add()
                .fact("Sales").at("Geo", "B").value("Amount", 2).add()
                .fact("Sales").at("Geo", "C").value("Amount", 4).add());
    }

    private static final String WORKED_OUT =
            "SELECT {[Measures].[Counted], [Measures].[Summed]} ON 0 FROM [Sales]";

    /** The same reading before and after forgetting, through the measures that walk the members. */
    @Test
    void theWorkedOutMeasuresReadTheSameAfterForgetting() {
        try (World world = world()) {
            assertThatMdx(world.run(WORKED_OUT)).cell(on("Measures", "Counted")).hasValue(3);
            assertThatMdx(world.run(WORKED_OUT)).cell(on("Measures", "Summed")).hasValue(7);

            world.connection().getCacheControl(null).flushSchemaCache();

            assertThatMdx(world.run(WORKED_OUT)).cell(on("Measures", "Counted")).hasValue(3);
            assertThatMdx(world.run(WORKED_OUT)).cell(on("Measures", "Summed")).hasValue(7);
        }
    }

    /** Clearing through the catalog cache is the same forgetting, and may always be asked for. */
    @Test
    void clearingThroughTheCatalogCacheIsTheSame() {
        try (World world = world()) {
            world.run(WORKED_OUT);

            assertThat(world.context().getCatalogCache()).isNotNull();
            assertThatCode(() -> world.context().getCatalogCache().clear()).doesNotThrowAnyException();

            assertThatMdx(world.run(WORKED_OUT)).cell(on("Measures", "Summed")).hasValue(7);
        }
    }

    /** A connection opened afterwards gets a catalog it can read. */
    @Test
    void aConnectionOpenedAfterwardsGetsAReadableCatalog() {
        try (World world = world()) {
            world.run(WORKED_OUT);
            world.context().getCatalogCache().clear();

            Connection fresh = world.connection();

            assertThat(fresh.getCatalog()).isNotNull();
            assertThatMdx(world.run(WORKED_OUT)).cell(on("Measures", "Counted")).hasValue(3);
        }
    }

    /**
     * The catalog is named for as long as the context lives, before the forgetting and after it: it was
     * given in code, so there is nothing to read again and nothing to drop.
     */
    @Test
    void theCatalogIsNamedBeforeAndAfter() {
        try (World world = world()) {
            assertThat(world.context().getCatalogCache().getCachedCatalogs()).hasSize(1);

            world.context().getCatalogCache().clear();

            assertThat(world.context().getCatalogCache().getCachedCatalogs()).hasSize(1);
        }
    }
}
