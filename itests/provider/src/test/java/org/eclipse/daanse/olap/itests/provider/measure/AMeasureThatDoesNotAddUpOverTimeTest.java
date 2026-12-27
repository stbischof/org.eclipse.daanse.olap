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
 * A measure that adds up over every dimension but time (Analysis Services' AverageOfChildren, FirstNonEmpty,
 * LastNonEmpty): a cell sums its facts at each day and makes the days one value -- their mean, the first or
 * the last one with a value. The average rate of a currency over all time is the mean of its days, not of the
 * yearly means; the end of day rate is the last day's; over two currencies the days' rates add up.
 */
class AMeasureThatDoesNotAddUpOverTimeTest {

    private static World rates() {
        return World.of(Olap.catalog("Rates")
                .cube("Rates", c -> c
                        .dimension("Time", d -> d.time().hierarchy(h -> h.level("Year").level("Day")))
                        .dimension("Currency", d -> d.hierarchy(h -> h.allMember("All Currencies").level("Currency")))
                        .measure("Mean Rate", m -> m.aggregator(AggregatorDef.OverTime.AVERAGE_OF_CHILDREN))
                        .measure("Start Rate", m -> m.aggregator(AggregatorDef.OverTime.FIRST_NON_EMPTY))
                        .measure("End Rate", m -> m.aggregator(AggregatorDef.OverTime.LAST_NON_EMPTY)))
                .build(), store -> {
                    for (String[] rate : new String[][] { { "EUR", "2024", "D1", "0.9" }, { "EUR", "2024", "D2", "1.0" },
                            { "EUR", "2025", "D3", "1.2" }, { "USD", "2024", "D1", "1" }, { "USD", "2024", "D2", "1" },
                            { "USD", "2025", "D3", "1" }, { "GBP", "2024", "D2", "0.8" } }) {
                        double value = Double.parseDouble(rate[3]);
                        store.fact("Rates").at("Currency", rate[0]).at("Time", rate[1], rate[2])
                                .value("Mean Rate", value).value("Start Rate", value).value("End Rate", value).add();
                    }
                });
    }

    private static double cell(World world, String measure, String where) {
        return ((Number) world.run("SELECT {[Measures].[" + measure + "]} ON 0 FROM [Rates] WHERE " + where).view()
                .orElseThrow().cell(Coord.of(0)).orElseThrow().value()).doubleValue();
    }

    @Test
    void theMeanIsTheMeanOfTheDaysWithAValue() {
        try (World world = rates()) {
            assertThat(cell(world, "Mean Rate", "[Currency].[Currency].[EUR]")).isCloseTo(3.1 / 3, within(1e-12));
            assertThat(cell(world, "Mean Rate", "([Currency].[Currency].[EUR], [Time].[Time].[2024])"))
                    .isCloseTo(0.95, within(1e-12));
            // the one day with a rate, not three days of which two are empty
            assertThat(cell(world, "Mean Rate", "[Currency].[Currency].[GBP]")).isCloseTo(0.8, within(1e-12));
        }
    }

    @Test
    void overTheOtherDimensionsTheDaysAddUp() {
        try (World world = rates()) {
            // each day the three currencies' rates summed, then the mean of the days: (1.9 + 2.8 + 2.2) / 3
            assertThat(cell(world, "Mean Rate", "[Currency].[Currency].[All Currencies]"))
                    .isCloseTo(6.9 / 3, within(1e-12));
        }
    }

    @Test
    void theFirstAndTheLastAreTheDaysWithAValue() {
        try (World world = rates()) {
            assertThat(cell(world, "Start Rate", "[Currency].[Currency].[EUR]")).isCloseTo(0.9, within(1e-12));
            assertThat(cell(world, "End Rate", "[Currency].[Currency].[EUR]")).isCloseTo(1.2, within(1e-12));
            assertThat(cell(world, "End Rate", "([Currency].[Currency].[EUR], [Time].[Time].[2024])"))
                    .isCloseTo(1.0, within(1e-12));
            assertThat(cell(world, "End Rate", "[Currency].[Currency].[GBP]")).isCloseTo(0.8, within(1e-12));
        }
    }

    @Test
    void aSetOfYearsRunsOverTheDaysOfBoth() {
        try (World world = rates()) {
            double mean = ((Number) world.run("WITH MEMBER [Time].[Time].[Both] AS Aggregate({[Time].[Time].[2024],"
                    + " [Time].[Time].[2025]}) SELECT {[Measures].[Mean Rate]} ON 0 FROM [Rates] WHERE"
                    + " ([Time].[Time].[Both], [Currency].[Currency].[EUR])").view().orElseThrow().cell(Coord.of(0)).orElseThrow().value())
                    .doubleValue();
            // the mean of the three days, not the mean of the two years' means (1.075)
            assertThat(mean).isCloseTo(3.1 / 3, within(1e-12));
        }
    }
}
