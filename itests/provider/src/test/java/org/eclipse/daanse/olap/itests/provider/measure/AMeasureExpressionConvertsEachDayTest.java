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
package org.eclipse.daanse.olap.itests.provider.measure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.junit.jupiter.api.Test;

/**
 * A measure expression converts each day's sales at that day's rate (Analysis Services' MeasureExpression
 * {@code [Sales] / [Rate]}): sales reach the currency through the rates, which share the day with them. A
 * cell sums its sales of each day, divides by the day's rate, cuts the quotient to four decimals as a
 * Currency keeps it, and sums the days; at the direct slice, US dollars, the sales are read as they are. Over
 * a set of currencies a day divides by their rates' sum.
 */
class AMeasureExpressionConvertsEachDayTest {

    private static World shop() {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Time", d -> d.time().hierarchy(h -> h.level("Year").level("Day")))
                        .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Products").level("Product")))
                        .dimension("Currency", d -> d.hierarchy(h -> h.noAllMember()
                                .defaultMember("[Currency].[Currency].[USD]").level("Currency")))
                        .measureGroup("Sales", g -> g.dimension("Time").dimension("Product")
                                .dimensionThroughGroup("Currency", "Rates", "[Currency].[Currency].[USD]")
                                .factSet("sales"))
                        .measure("Sales", "Amount", m -> m.dividedBy("Rate", 4))
                        .measureGroup("Rates", g -> g.dimension("Time").dimension("Currency").factSet("rates"))
                        .measure("Rates", "Rate", m -> m.aggregator(AggregatorDef.OverTime.AVERAGE_OF_CHILDREN)))
                .build(), store -> {
                    store.fact("sales").at("Time", "2024", "D1").at("Product", "A").value("Amount", 1.0).add();
                    store.fact("sales").at("Time", "2024", "D1").at("Product", "B").value("Amount", 2.0).add();
                    store.fact("sales").at("Time", "2024", "D2").at("Product", "A").value("Amount", 33.3337).add();
                    store.fact("sales").at("Time", "2025", "D3").at("Product", "A").value("Amount", 10.0).add();
                    for (Object[] rate : new Object[][] { { "EUR", "2024", "D1", 0.3 }, { "EUR", "2024", "D2", 1.1 },
                            { "EUR", "2025", "D3", 1.2 }, { "USD", "2024", "D1", 1.0 }, { "USD", "2024", "D2", 1.0 },
                            { "USD", "2025", "D3", 1.0 }, { "GBP", "2024", "D2", 0.8 } }) {
                        store.fact("rates").at("Currency", (String) rate[0]).at("Time", (String) rate[1], (String) rate[2])
                                .value("Rate", rate[3]).add();
                    }
                });
    }

    private static double amount(World world, String where) {
        return ((Number) world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]" + where).view().orElseThrow()
                .cell(Coord.of(0)).orElseThrow().value()).doubleValue();
    }

    @Test
    void atTheDirectSliceTheSalesAreReadAsTheyAre() {
        try (World world = shop()) {
            assertThat(amount(world, "")).as("the default member, US dollars").isCloseTo(46.3337, within(1e-9));
            assertThat(amount(world, " WHERE [Currency].[Currency].[USD]")).isCloseTo(46.3337, within(1e-9));
        }
    }

    @Test
    void eachDayIsDividedByItsRateAndCutToFourDecimals() {
        try (World world = shop()) {
            // 3 / 0.3 = 10 on the first day -- its two sales together, not 3.3333 + 6.6666 -- then 30.3033 and 8.3333
            assertThat(amount(world, " WHERE [Currency].[Currency].[EUR]")).isEqualTo(48.6366);
            // within a cell, the cell's sales of each day: product A alone
            assertThat(amount(world, " WHERE ([Currency].[Currency].[EUR], [Product].[Product].[A])"))
                    .isEqualTo(41.9699);
        }
    }

    @Test
    void aDayWithoutARateAddsNothing() {
        try (World world = shop()) {
            assertThat(amount(world, " WHERE [Currency].[Currency].[GBP]")).isEqualTo(41.6671);
        }
    }

    @Test
    void overASetOfCurrenciesADayIsDividedByTheirRatesSum() {
        try (World world = shop()) {
            double both = ((Number) world.run("WITH MEMBER [Currency].[Currency].[Both] AS Aggregate({"
                    + "[Currency].[Currency].[EUR], [Currency].[Currency].[GBP]}) SELECT {[Measures].[Amount]} ON 0"
                    + " FROM [Sales] WHERE [Currency].[Currency].[Both]").view().orElseThrow().cell(Coord.of(0))
                    .orElseThrow().value()).doubleValue();
            // 10, 33.3337 / 1.9 = 17.5440, 8.3333
            assertThat(both).isEqualTo(35.8773);
        }
    }
}
