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
package org.eclipse.daanse.olap.itests.common.execution;

import static org.eclipse.daanse.olap.testkit.world.ConcurrentQueries.assertThatConcurrently;

import java.time.Duration;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Several threads asking one context at the same time see what a single thread sees, cells and members alike.
 *
 * <pre>
 * Store        Channel   Amount
 * DE / Berlin  Shop        10
 * DE / Jena    Web         20
 * FR / Paris   Shop        40
 * </pre>
 */
class ConcurrentQueriesTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";
    private static final String CITIES =
            "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";
    private static final String COUNTRIES =
            "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[Country].Members ON 1 FROM [Sales]";
    private static final String CROSSED = "SELECT {[Measures].[Amount]} ON 0, NON EMPTY"
            + " Crossjoin([Store].[Store].[Country].Members, [Channel].[Channel].[Channel].Members) ON 1"
            + " FROM [Sales]";
    private static final String SORTED = "SELECT {[Measures].[Amount]} ON 0,"
            + " Order([Store].[Store].[City].Members, [Measures].[Amount], BDESC) ON 1 FROM [Sales]";
    private static final String FILTERED = "SELECT {[Measures].[Amount]} ON 0,"
            + " Filter([Store].[Store].[City].Members, [Measures].[Amount] > 15) ON 1 FROM [Sales]";

    static World shop() {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                        .dimension("Channel", d -> d.hierarchy(h -> h.level("Channel")))
                        .measure("Amount"))
                .build(), store -> store
                        .fact("Sales").at("Store", "DE", "Berlin").at("Channel", "Shop").value("Amount", 10).add()
                        .fact("Sales").at("Store", "DE", "Jena").at("Channel", "Web").value("Amount", 20).add()
                        .fact("Sales").at("Store", "FR", "Paris").at("Channel", "Shop").value("Amount", 40).add());
    }

    @Nested
    class WhenManyThreadsAskTheSameContext {

        @Test
        void everyQueryHoldsTheValuesItHoldsWhenItRunsAlone() {
            try (World world = shop()) {
                assertThatConcurrently(world)
                        .asking(TOTAL, 70)
                        .asking(CITIES, 10, 20, 40)
                        .asking(COUNTRIES, 30, 40)
                        .asking(CROSSED, 10, 20, 40)
                        .asking(SORTED, 40, 20, 10)
                        .asking(FILTERED, 20, 40)
                        .runs(6, Duration.ofSeconds(1))
                        .ranAtLeast(6)
                        .allAgree();
            }
        }

        @Test
        void noExecutionIsLostOverAFixedNumberOfRounds() {
            try (World world = shop()) {
                assertThatConcurrently(world)
                        .asking(CITIES, 10, 20, 40)
                        .asking(COUNTRIES, 30, 40)
                        .asking(SORTED, 40, 20, 10)
                        .runs(4, 8)
                        .ranAtLeast(32)
                        .allAgree();
            }
        }
    }

    @Nested
    class WhenTheCellsAreFlushedWhileTheThreadsAsk {

        @Test
        void everyQueryStillHoldsItsValuesAndEveryThreadEnds() {
            try (World world = shop()) {
                assertThatConcurrently(world)
                        .asking(CITIES, 10, 20, 40)
                        .asking(COUNTRIES, 30, 40)
                        .asking(CROSSED, 10, 20, 40)
                        .flushingCellsBetweenRounds()
                        .runs(4, Duration.ofSeconds(1))
                        .ranAtLeast(4)
                        .allAgree();
            }
        }
    }

    @Nested
    class WhenARegionOrTheCatalogCacheIsFlushedWhileTheThreadsAsk {

        /** Flushing the measures region of the cube after a round leaves every answer as it was. */
        @Test
        void aFlushedRegionChangesNoAnswer() {
            try (World world = shop()) {
                assertThatConcurrently(world)
                        .asking(CITIES, 10, 20, 40)
                        .asking(COUNTRIES, 30, 40)
                        .forgettingBetweenRounds(w -> {
                            var control = w.connection().getCacheControl(null);
                            control.flush(control.createMeasuresRegion(w.cube("Sales")));
                        })
                        .runs(4, Duration.ofSeconds(1))
                        .ranAtLeast(4)
                        .allAgree();
            }
        }

        /** Clearing the catalog cache of the context after a round leaves every answer as it was. */
        @Test
        void aClearedCatalogCacheChangesNoAnswer() {
            try (World world = shop()) {
                assertThatConcurrently(world)
                        .asking(CITIES, 10, 20, 40)
                        .asking(SORTED, 40, 20, 10)
                        .forgettingBetweenRounds(w -> {
                            var cache = w.context().getCatalogCache();
                            if (cache != null) {
                                cache.clear();
                            }
                        })
                        .runs(4, Duration.ofSeconds(1))
                        .ranAtLeast(4)
                        .allAgree();
            }
        }
    }
}
