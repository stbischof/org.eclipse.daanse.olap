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
package org.eclipse.daanse.olap.itests.function.time;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A formula with Ytd or ParallelPeriod without a member, under a calculated slicer member that aggregates
 * a set of another hierarchy: the cell is the earlier period's value under that aggregated slicer. The
 * measures carry the higher solve order, so they are worked out over the aggregate, not inside it.
 *
 * <pre>
 * Time: 2024 > Q1 {x 10 / buyer 1, y 20 / buyer 2}, Q2 {x 30 / buyer 1}       2025: no facts
 * H: x, y; [Both] = Aggregate({x, y}) with a high solve order and a format
 * </pre>
 */
class YtdUnderAnAggregatedSlicerTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Time", d -> d.time().hierarchy(h -> h.noAllMember().level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                            .level("Quarter", l -> l.kind(LevelKind.TIME_QUARTERS))))
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                    .measure("X").measure("Buyers", m -> m.aggregator(AggregatorDef.Standard.DISTINCT_COUNT))
                    .calculatedMember("Both", "Aggregate({[H].[H].[x], [H].[H].[y]})", m -> m.hierarchy("[H].[H]").solveOrder(50).formatString("#,##0.0")))
            .build(), store -> {
                store.fact("Sales").at("Time", 2024, "Q1").at("H", "x").value("X", 10).value("Buyers", 1).add();
                store.fact("Sales").at("Time", 2024, "Q1").at("H", "y").value("X", 20).value("Buyers", 2).add();
                store.fact("Sales").at("Time", 2024, "Q2").at("H", "x").value("X", 30).value("Buyers", 1).add();
                // declared after the facts: members come in declaration order, and 2025 must follow 2024
                store.members("Time").add(2025, "Q1").add(2025, "Q2");
            }));

    private static final String T = "[Time].[Time]";

    /** The earlier period under the aggregated slicer; the distinct count counts over the whole set. */
    @Test
    void theEarlierPeriodUnderTheAggregatedSlicer(World world) {
        String mdx = "WITH MEMBER [Measures].[Before] AS '([Measures].[X], ParallelPeriod(" + T + ".[Year]))', SOLVE_ORDER = 100 "
                + "MEMBER [Measures].[BuyersYtd] AS 'Sum(Ytd(), [Measures].[Buyers])', SOLVE_ORDER = 100 "
                + "SELECT {[Measures].[Before], [Measures].[BuyersYtd]} ON 0, {" + T + ".[2025].[Q1], " + T + ".[2024].[Q2]} ON 1 FROM [Sales] WHERE [H].[H].[Both]";
        var result = world.run(mdx);

        assertThatMdx(result).cell(on("Time", "Q1"), on("Measures", "Before")).hasValue(30);
        assertThatMdx(result).cell(on("Time", "Q2"), on("Measures", "Before")).isEmpty();
        // Q1 and Q2 of 2024 under {x, y}: buyers 1 and 2 in Q1, 1 in Q2 -- counted once each, 3 summed over Ytd is 3 + 1
        assertThatMdx(result).cell(on("Time", "Q2"), on("Measures", "BuyersYtd")).hasValue(3);
    }

    /** A year without facts shows the earlier year's value; the difference is its negative; CoalesceEmpty fills with nought. */
    @Test
    void aYearWithoutFacts(World world) {
        String mdx = "WITH MEMBER [Measures].[Before] AS '([Measures].[X], ParallelPeriod(" + T + ".[Year]))', SOLVE_ORDER = 100 "
                + "MEMBER [Measures].[Diff] AS 'CoalesceEmpty([Measures].[X], 0) - [Measures].[Before]', SOLVE_ORDER = 100 "
                + "SELECT {[Measures].[X], [Measures].[Before], [Measures].[Diff]} ON 0, {" + T + ".[2025]} ON 1 FROM [Sales] WHERE [H].[H].[Both]";
        var result = world.run(mdx);

        assertThatMdx(result).cell(on("Time", "2025"), on("Measures", "X")).isEmpty();
        assertThatMdx(result).cell(on("Time", "2025"), on("Measures", "Before")).hasValue(60);
        assertThatMdx(result).cell(on("Time", "2025"), on("Measures", "Diff")).hasValue(-60);
    }
}
