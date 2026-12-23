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
 * ParallelPeriod(level, lag, member) climbs to the ancestor on the level, goes lag periods back (a negative
 * lag forward, nought the member itself) and gives the member in the same relative place below; where the
 * earlier period or the cousin is missing, the null member.
 *
 * <pre>
 * 2024 > Q1..Q4 > three months each        2025 > Q1..Q4, Q2 with two months only (M4, M5)
 * X = year * 100 + month
 * </pre>
 */
class ParallelPeriodTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Time", d -> d.time().hierarchy(h -> h.noAllMember().level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                            .level("Quarter", l -> l.kind(LevelKind.TIME_QUARTERS)).level("Month", l -> l.kind(LevelKind.TIME_MONTHS))))
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                    .measure("X"))
            .build(), store -> {
                for (int y : new int[] { 2024, 2025 }) {
                    for (int m = 1; m <= 12; m++) {
                        if (y == 2025 && m == 6) {
                            continue;   // a shorter quarter
                        }
                        store.fact("Sales").at("Time", y, "Q" + ((m - 1) / 3 + 1), "M" + m).at("H", "h").value("X", (y % 100) * 100 + m).add();
                    }
                }
            }));

    private static final String T = "[Time].[Time]";
    private static final String AUGUST = T + ".[2025].[Q3].[M8]";

    private static String rows(String set) {
        return "SELECT {[Measures].[X]} ON 0, " + set + " ON 1 FROM [Sales]";
    }

    private static String asked(String formula, String slicer) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]" + (slicer == null ? "" : " WHERE " + slicer);
    }

    /** A lag back, a negative lag forward, nought the member itself. */
    @Test
    void backForwardAndItself(World world) {
        assertThatMdx(world.run(rows("{ParallelPeriod(" + T + ".[Year], 1, " + AUGUST + ")}"))).rows().hasUniqueNames(T + ".[2024].[Q3].[M8]");
        assertThatMdx(world.run(rows("{ParallelPeriod(" + T + ".[Year], -1, " + T + ".[2024].[Q1].[M1])}"))).rows().hasUniqueNames(T + ".[2025].[Q1].[M1]");
        assertThatMdx(world.run(rows("{ParallelPeriod(" + T + ".[Year], 0, " + AUGUST + ")}"))).rows().hasUniqueNames(AUGUST);
    }

    /** Where the earlier period or the cousin is missing: the null member, an empty axis, its unique name. */
    @Test
    void whereThePeriodOrTheCousinIsMissingTheNullMember(World world) {
        assertThatMdx(world.run(rows("{ParallelPeriod(" + T + ".[Year], 1, " + T + ".[2024].[Q1].[M1])}"))).rows().isEmpty();
        assertThatMdx(world.run(rows("{ParallelPeriod(" + T + ".[Quarter], 1, " + T + ".[2025].[Q3].[M9])}"))).rows().isEmpty();
        assertThatMdx(world.run(asked("ParallelPeriod(" + T + ".[Year], 1, " + T + ".[2024].[Q1].[M1]).UniqueName", null)))
                .cell(on("Measures", "Asked")).isEmpty();
    }

    /** With the level only: lag one and the current member from the slicer; a level below it: null. */
    @Test
    void withTheLevelOnly(World world) {
        assertThatMdx(world.run(asked("ParallelPeriod(" + T + ".[Quarter]).UniqueName", AUGUST))).cell(on("Measures", "Asked")).hasValue(T + ".[2025].[Q2].[M5]");
        assertThatMdx(world.run(asked("ParallelPeriod(" + T + ".[Year]).UniqueName", AUGUST))).cell(on("Measures", "Asked")).hasValue(T + ".[2024].[Q3].[M8]");
        assertThatMdx(world.run(asked("ParallelPeriod(" + T + ".[Month]).UniqueName", T + ".[2025].[Q3]"))).cell(on("Measures", "Asked")).isEmpty();
    }

    /** Without an argument: the current time member and the level of its parent; on the top level, null. */
    @Test
    void withoutAnArgument(World world) {
        assertThatMdx(world.run(asked("ParallelPeriod().UniqueName", AUGUST))).cell(on("Measures", "Asked")).hasValue(T + ".[2025].[Q2].[M5]");
        assertThatMdx(world.run(asked("ParallelPeriod().UniqueName", T + ".[2025]"))).cell(on("Measures", "Asked")).isEmpty();
    }

    /** A member for the level stands for its level; a level found at run time works the same. */
    @Test
    void aMemberForTheLevelAndALevelFoundAtRunTime(World world) {
        assertThatMdx(world.run(rows("{ParallelPeriod(" + T + ".[2024], 1, " + AUGUST + ")}"))).rows().hasUniqueNames(T + ".[2024].[Q3].[M8]");
        assertThatMdx(world.run(rows("{ParallelPeriod(" + T + ".Levels(\"Year\"), 1, " + AUGUST + ")}"))).rows().hasUniqueNames(T + ".[2024].[Q3].[M8]");
    }

    /** The smallest integer as the lag: empty cells, no overflow. */
    @Test
    void theSmallestIntegerAsTheLag(World world) {
        assertThatMdx(world.run(asked("([Measures].[X], ParallelPeriod(" + T + ".[Year], -2147483648, " + AUGUST + "))", null))).cell(on("Measures", "Asked")).isEmpty();
    }
}
