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
 * PeriodsToDate(level, member) gives the members of the member's level from the first descendant of its
 * ancestor on the level up to the member, in hierarchy order -- the same set as the range from that first
 * one to the member.
 *
 * <pre>
 * Time: 2025 > Q1 {M1 1, M2 2, M3 4}, Q2 {M4 8, M5 16, M6 32}      Weeks: 2025 > W1..W6, one per month
 * Geo: All > P > {a 1, b 2, c 4}
 * </pre>
 */
class PeriodsToDateTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Time", d -> d.time()
                            .hierarchy("Time", h -> h.noAllMember().level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                                    .level("Quarter", l -> l.kind(LevelKind.TIME_QUARTERS)).level("Month", l -> l.kind(LevelKind.TIME_MONTHS)))
                            .hierarchy("Weeks", h -> h.noAllMember().level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                                    .level("Week", l -> l.kind(LevelKind.TIME_WEEKS))))
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Parent").level("Child")))
                    .measure("X"))
            .build(), store -> {
                String[] geo = { "a", "b", "c" };
                for (int m = 1; m <= 6; m++) {
                    store.fact("Sales").at("Time", 2025, m <= 3 ? "Q1" : "Q2", "M" + m).atHierarchy("Time", "Weeks", 2025, "W" + m)
                            .at("Geo", "P", geo[(m - 1) % 3]).value("X", 1 << (m - 1)).add();
                }
            }));

    private static final String T = "[Time].[Time]";
    private static final String M5 = T + ".[2025].[Q2].[M5]";

    private static String rows(String set) {
        return "SELECT {[Measures].[X]} ON 0, " + set + " ON 1 FROM [Sales]";
    }

    private static String asked(String formula, String slicer) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]" + (slicer == null ? "" : " WHERE " + slicer);
    }

    /** From the first member under the ancestor on the level up to the member: the same as the range. */
    @Test
    void fromTheFirstUnderTheAncestorUpToTheMember(World world) {
        assertThatMdx(world.run(rows("PeriodsToDate(" + T + ".[Quarter], " + M5 + ")"))).rows().hasNames("M4", "M5");
        assertThatMdx(world.run(rows(T + ".[2025].[Q2].[M4] : " + M5))).rows().hasNames("M4", "M5");
        assertThatMdx(world.run(rows("PeriodsToDate(" + T + ".[Year], " + M5 + ")"))).rows().hasNames("M1", "M2", "M3", "M4", "M5");
        assertThatMdx(world.run(asked("Sum(PeriodsToDate(" + T + ".[Year], " + M5 + "), [Measures].[X])", null))).cell(on("Measures", "Asked")).hasValue(31);
    }

    /** On the level itself, only the member. */
    @Test
    void onTheLevelItselfOnlyTheMember(World world) {
        assertThatMdx(world.run(rows("PeriodsToDate(" + T + ".[Quarter], " + T + ".[2025].[Q2])"))).rows().hasNames("Q2");
    }

    /** Without a member, the current member of the level's hierarchy, from the slicer. */
    @Test
    void withoutAMemberTheCurrentMemberFromTheSlicer(World world) {
        assertThatMdx(world.run(asked("Sum(PeriodsToDate(" + T + ".[Year]), [Measures].[X])", T + ".[2025].[Q1].[M3]"))).cell(on("Measures", "Asked")).hasValue(7);
    }

    /** Without any argument: the current time member with the level of its parent; on the top level, nothing. */
    @Test
    void withoutAnArgumentTheCurrentTimeMemberWithItsParentsLevel(World world) {
        String mdx = "WITH MEMBER [Measures].[Running] AS 'Sum(PeriodsToDate(), [Measures].[X])' "
                + "SELECT {[Measures].[Running]} ON 0, {" + T + ".[2025].[Q2].[M4], " + M5 + ", " + T + ".[2025]} ON 1 FROM [Sales]";
        var result = world.run(mdx);

        assertThatMdx(result).cell(on("Time", "M4"), on("Measures", "Running")).hasValue(8);
        assertThatMdx(result).cell(on("Time", "M5"), on("Measures", "Running")).hasValue(24);
        assertThatMdx(result).cell(on("Time", "2025"), on("Measures", "Running")).isEmpty();
    }

    /** A hierarchy that is no time hierarchy works the same. */
    @Test
    void aHierarchyThatIsNoTimeHierarchy(World world) {
        assertThatMdx(world.run(rows("PeriodsToDate([Geo].[Geo].[Parent], [Geo].[Geo].[P].[b])"))).rows().hasNames("a", "b");
    }

    /** Each of two time hierarchies of one dimension, along its own levels. */
    @Test
    void eachOfTwoTimeHierarchiesAlongItsOwnLevels(World world) {
        assertThatMdx(world.run(rows("PeriodsToDate([Time].[Weeks].[Year], [Time].[Weeks].[2025].[W2])"))).rows().hasNames("W1", "W2");
        assertThatMdx(world.run(asked("Sum(PeriodsToDate([Time].[Weeks].[Year], [Time].[Weeks].[2025].[W2]), [Measures].[X])", null))).cell(on("Measures", "Asked")).hasValue(3);
    }
}
