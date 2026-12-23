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
import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Ytd without an argument takes the current member of the time hierarchy, from the axis, the slicer or
 * Generate; on the All member the result is empty.
 *
 * <pre>
 * Time: All > 2025 > Q1 {M1 1, M2 2}, Q2 {M3 4, M4 8}        H: a, b, c        Both = Sales + Other over the same Time
 * </pre>
 */
class YtdWithoutAnArgumentTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .dimension("Time", d -> d.time().hierarchy(h -> h.allMember("All Time").level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                    .level("Quarter", l -> l.kind(LevelKind.TIME_QUARTERS)).level("Month", l -> l.kind(LevelKind.TIME_MONTHS))))
            .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
            .cube("Sales", c -> c.dimension("Time").dimension("H").measure("X"))
            .cube("Other", c -> c.dimension("Time").measure("Cost"))
            .virtualCube("Both", v -> v.cube("Sales").cube("Other").dimension("Time").dimension("H").measure("Sales", "X").measure("Other", "Cost"))
            .build(), store -> {
                for (int m = 1; m <= 4; m++) {
                    store.fact("Sales").at("Time", 2025, m <= 2 ? "Q1" : "Q2", "M" + m).at("H", "a").value("X", 1 << (m - 1)).add();
                    store.fact("Other").at("Time", 2025, m <= 2 ? "Q1" : "Q2", "M" + m).value("Cost", 10 * m).add();
                }
            }));

    private static final String T = "[Time].[Time]";
    private static final String MONTHS = T + ".[Month].Members";

    /** On the axis: the running sum since the start of the year, month by month. */
    @Test
    void fromTheAxisTheRunningSum(World world) {
        var result = world.run("WITH MEMBER [Measures].[Running] AS 'Sum(Ytd(), [Measures].[X])' SELECT {[Measures].[Running]} ON 0, " + MONTHS + " ON 1 FROM [Sales]");

        assertThatMdx(result).cell(on("Time", "M1"), on("Measures", "Running")).hasValue(1);
        assertThatMdx(result).cell(on("Time", "M3"), on("Measures", "Running")).hasValue(7);
        assertThatMdx(result).cell(on("Time", "M4"), on("Measures", "Running")).hasValue(15);
    }

    /** From the slicer: the sum up to that month, and TopCount sorts by it. */
    @Test
    void fromTheSlicer(World world) {
        assertThatMdx(world.run("WITH MEMBER [Measures].[Running] AS 'Sum(Ytd(), [Measures].[X])' SELECT {[Measures].[Running]} ON 0 FROM [Sales] WHERE " + T + ".[2025].[Q2].[M3]"))
                .cell(on("Measures", "Running")).hasValue(7);
        assertThatMdx(world.run("WITH MEMBER [Measures].[Running] AS 'Sum(Ytd(), [Measures].[X])' SELECT {[Measures].[Running]} ON 0, "
                + "TopCount(" + MONTHS + ", 2, [Measures].[Running]) ON 1 FROM [Sales]")).rows().hasNames("M4", "M3");
    }

    /** In a virtual cube with the shared time hierarchy. */
    @Test
    void inAVirtualCube(World world) {
        var result = world.run("WITH MEMBER [Measures].[Running] AS 'Sum(Ytd(), [Measures].[Cost])' SELECT {[Measures].[Running]} ON 0, " + MONTHS + " ON 1 FROM [Both]");

        assertThatMdx(result).cell(on("Time", "M3"), on("Measures", "Running")).hasValue(60);
    }

    /** Inside Generate: per input member the range up to it; with ALL in order, without ALL no doubles. */
    @Test
    void insideGenerate(World world) {
        String two = "{" + T + ".[2025].[Q1].[M2], " + T + ".[2025].[Q2].[M3]}";

        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Generate(" + two + ", {Ytd()}, ALL) ON 1 FROM [Sales]")).rows().hasNames("M1", "M2", "M1", "M2", "M3");
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Generate(" + two + ", {Ytd()}) ON 1 FROM [Sales]")).rows().hasNames("M1", "M2", "M3");
    }

    /** On the All member the result is empty. */
    @Test
    void onTheAllMemberItIsEmpty(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Ytd() ON 1 FROM [Sales]")).rows().isEmpty();
        assertThatMdx(world.run("WITH MEMBER [Measures].[Running] AS 'Sum(Ytd(), [Measures].[X])' SELECT {[Measures].[Running]} ON 0 FROM [Sales]"))
                .cell(on("Measures", "Running")).isEmpty();
    }
}
