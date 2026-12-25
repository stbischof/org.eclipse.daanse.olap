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

import static org.eclipse.daanse.olap.testkit.world.LoadAssert.assertThatLoading;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CachePolicyDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.result.ResultAssertions;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A catalog says per cube whether its cells are kept, with the same tags the relational art reads. A
 * cube tagged off reads every cell anew; its neighbour keeps them.
 *
 * <pre>
 * Sales  (daanse:cache.cells = off)      Stock
 * DE  10                                 DE  7
 * </pre>
 */
class ACubeTaggedNotToKeepCellsTest {

    static final String SALES = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Store].[Store].[DE]";
    static final String STOCK = "SELECT {[Measures].[Counted]} ON 0 FROM [Stock] WHERE [Store].[Store].[DE]";

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .meta("daanse:cache.cells", "off")
                    .dimension("Store", d -> d.hierarchy(h -> h.level("Country")))
                    .measure("Amount"))
            .cube("Stock", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("Country")))
                    .measure("Counted"))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Store", "DE").value("Amount", 10).add()
                .fact("Stock").at("Store", "DE").value("Counted", 7).add());
    }

    @Test
    void theTaggedCubeFetchesAgainAndTheOtherDoesNot() {
        try (World world = shop().tracing()) {
            world.run(SALES);
            world.run(STOCK);

            assertThatLoading(world, SALES).tookFetches(1);
            assertThatLoading(world, STOCK).fetchedNothing();
            // the second cube has members of its own: the value is there, not an empty cell read for nothing
            ResultAssertions.assertThatMdx(world.run(STOCK))
                    .cell(ResultAssertions.on("Measures", "Counted")).hasValue(7);
        }
    }

    @Test
    void theSwitchOfTheConfigurationBeatsEveryTag() {
        try (World world = shop().config("disableCaching", true).tracing()) {
            assertThatLoading(world, STOCK).tookFetches(1);
            assertThatLoading(world, STOCK).tookFetches(1);
        }
    }

    @Test
    void aCubeThatDeclaresNotToKeepCellsFetchesAgain() {
        CatalogDef declared = Olap.catalog("Shop")
                .cube("Stock", c -> c.cache(new CachePolicyDef(true, false))
                        .dimension("Store", d -> d.hierarchy(h -> h.level("Country")))
                        .measure("Counted"))
                .build();
        try (World world = World.of(declared, store -> store.fact("Stock").at("Store", "DE").value("Counted", 7).add())
                .tracing()) {
            world.run(STOCK);

            assertThatLoading(world, STOCK).tookFetches(1);
        }
    }

    /**
     * The finest word wins and an unreadable one falls back to the coarser: the catalog keeps nothing, a cube that
     * says on keeps its cells, a cube whose tag says something unreadable keeps none, as the catalog says.
     */
    @Test
    void theFinestReadableTagWinsAndAnUnreadableOneFallsBackToTheCatalog() {
        CatalogDef tagged = Olap.catalog("Shop").meta("daanse:cache.mode", "off")
                .cube("Sales", c -> c.meta("daanse:cache.cells", "on")
                        .dimension("Store", d -> d.hierarchy(h -> h.level("Country"))).measure("Amount"))
                .cube("Stock", c -> c.meta("daanse:cache.cells", "banana")
                        .dimension("Store", d -> d.hierarchy(h -> h.level("Country"))).measure("Counted"))
                .build();
        try (World world = World.of(tagged, store -> store.fact("Sales").at("Store", "DE").value("Amount", 10).add()
                .fact("Stock").at("Store", "DE").value("Counted", 7).add()).tracing()) {
            world.run(SALES);
            world.run(STOCK);

            assertThatLoading(world, SALES).fetchedNothing();
            assertThatLoading(world, STOCK).tookFetches(1);
        }
    }
}
