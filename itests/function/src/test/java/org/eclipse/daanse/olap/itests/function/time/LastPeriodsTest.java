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

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.testkit.result.ResultAssertions;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * LastPeriods(n, m) gives |n| consecutive members of m's level, ending at m for a positive n and starting
 * at m for a negative one, across parents and clamped at the ends of the level.
 *
 * <pre>
 * G: R1 > {c1 > {g1, g2}, c2 > {g3, g4}}, R2 > {c3 > {g5, g6}, c4 > {g7, g8}}      H: All > {x, y}      Time: M1..M4
 * </pre>
 */
class LastPeriodsTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("G", d -> d.hierarchy(h -> h.noAllMember().level("Root").level("Child").level("Grandchild")))
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                    .dimension("Time", d -> d.time().hierarchy(h -> h.noAllMember().level("Month", l -> l.kind(LevelKind.TIME_MONTHS))))
                    .measure("X"))
            .build(), store -> {
                for (int g = 1; g <= 8; g++) {
                    store.fact("Sales").at("G", "R" + ((g - 1) / 4 + 1), "c" + ((g - 1) / 2 + 1), "g" + g).at("H", g % 2 == 0 ? "x" : "y")
                            .at("Time", "M" + ((g - 1) % 4 + 1)).value("X", g).add();
                }
            }));

    private static String rows(String set) {
        return "SELECT {[Measures].[X]} ON 0, " + set + " ON 1 FROM [Sales]";
    }

    /** By n: the members, across parents, clamped at the ends, nothing for nought, NULL or a null member. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "LastPeriods(3, [G].[G].[R2].[c3].[g5])           | g3,g4,g5",
            "LastPeriods(-3, [G].[G].[R2].[c3].[g6])          | g6,g7,g8",
            "LastPeriods(10, [G].[G].[R1].[c1].[g2])          | g1,g2",
            "LastPeriods(-10, [G].[G].[R2].[c4].[g7])         | g7,g8",
            "LastPeriods(2, [G].[G].[R2])                     | R1,R2",
            "LastPeriods(1, [G].[G].[R2].[c3].[g5])           | g5",
            "LastPeriods(-1, [G].[G].[R2].[c3].[g5])          | g5",
            "LastPeriods(0, [G].[G].[R2].[c3].[g5])           | ''",
            "LastPeriods(NULL, [G].[G].[R2].[c3].[g5])        | ''",
            "LastPeriods(2, [G].[G].[R2].[c4].[g8].NextMember) | ''",
            "LastPeriods(1, [H])                              | All H",
            "LastPeriods(5, [H].[H].[All H])                  | All H" })
    void byN(String call, String names, World world) {
        if (names.isEmpty()) {
            assertThatMdx(world.run(rows(call))).rows().isEmpty();
        } else {
            assertThatMdx(world.run(rows(call))).rows().hasNames(names.split(","));
        }
    }

    /** With n only: the current time member, here from the slicer. */
    @Test
    void withNOnlyTheCurrentTimeMember(World world) {
        // Time is in the slicer, so the set is read through a measure rather than put on an axis of its own
        assertThatMdx(world.run("WITH MEMBER [Measures].[Set] AS 'SetToStr(LastPeriods(2))' SELECT {[Measures].[Set]} ON 0 FROM [Sales] WHERE [Time].[Time].[M3]"))
                .cell(ResultAssertions.on("Measures", "Set")).hasValue("{[Time].[Time].[M2], [Time].[Time].[M3]}");
    }
}
