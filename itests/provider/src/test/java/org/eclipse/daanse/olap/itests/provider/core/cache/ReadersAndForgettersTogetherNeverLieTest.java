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

import static org.eclipse.daanse.olap.testkit.world.ConcurrentQueries.assertThatConcurrently;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Readers and forgetters at the same time: a reading is either right or it fails, never quietly wrong.
 *
 * <pre>
 * Geo    Sold (Sales)   Back (Returns)
 * A             1              16
 * B             2              32
 * C             4              64
 * Net draws on both.
 * </pre>
 *
 * Several threads ask questions whose answers are known, and between their readings something is forgotten
 * -- the measures of one cube, the measures of the other, the cells of the cube that draws on both, and
 * everything the catalog has cached. The rounds take turns through the four, so every kind of forgetting
 * meets every reader. The amounts are powers of two, so a reading built from half-forgotten cells cannot
 * land on a right answer by chance.
 */
class ReadersAndForgettersTogetherNeverLieTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop")
            .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
            .cube("Sales", c -> c.dimension("Geo").measure("Sold"))
            .cube("Returns", c -> c.dimension("Geo").measure("Back"))
            .virtualCube("Net", v -> v.cube("Sales").cube("Returns").dimension("Geo")
                    .measure("Sales", "Sold").measure("Returns", "Back"))
            .build();

    private static World world() {
        return World.of(CATALOG, store -> store
                .fact("Sales").at("Geo", "A").value("Sold", 1).add()
                .fact("Sales").at("Geo", "B").value("Sold", 2).add()
                .fact("Sales").at("Geo", "C").value("Sold", 4).add()
                .fact("Returns").at("Geo", "A").value("Back", 16).add()
                .fact("Returns").at("Geo", "B").value("Back", 32).add()
                .fact("Returns").at("Geo", "C").value("Back", 64).add());
    }

    /** The cells of one cube, forgotten through the region its measures name. */
    private static void forgetCellsOf(World world, String cube) {
        CacheControl control = world.connection().getCacheControl(null);
        control.flush(control.createMeasuresRegion(world.cube(cube)));
    }

    @Test
    void whatIsReadIsRightWhileOthersForget() {
        try (World world = world()) {
            assertThatConcurrently(world)
                    .asking("SELECT {[Measures].[Sold]} ON 0 FROM [Sales]", 7)
                    .asking("SELECT {[Measures].[Sold]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]",
                            1, 2, 4)
                    .asking("SELECT {[Measures].[Back]} ON 0 FROM [Returns]", 112)
                    .asking("SELECT {[Measures].[Sold], [Measures].[Back]} ON 0 FROM [Net]", 7, 112)
                    .asking("SELECT {[Measures].[Sold]} ON 0 FROM [Net] WHERE [Geo].[Geo].[B]", 2)
                    .forgettingBetweenRounds(each -> forgetCellsOf(each, "Sales"))
                    .forgettingBetweenRounds(each -> forgetCellsOf(each, "Returns"))
                    .forgettingBetweenRounds(each -> forgetCellsOf(each, "Net"))
                    .forgettingBetweenRounds(each -> each.connection().getCacheControl(null).flushSchemaCache())
                    .choosingWithSeed(20261002L)
                    .runs(4, 12)
                    .allAgree()
                    .ranAtLeast(40);
        }
    }
}
