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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * OpeningPeriod and ClosingPeriod give the first and the last descendant of a member on a level.
 *
 * <pre>
 * Time (default member 2025): 2025 > Q1 {M1 1, M2 2}, Q2 {M3 4, M4 8}       Geo: All > Country > Region > Town
 * </pre>
 */
class OpeningAndClosingPeriodTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Time", d -> d.time().hierarchy(h -> h.noAllMember().defaultMember("[Time].[Time].[2025]")
                            .level("Year", l -> l.kind(LevelKind.TIME_YEARS)).level("Quarter", l -> l.kind(LevelKind.TIME_QUARTERS))
                            .level("Month", l -> l.kind(LevelKind.TIME_MONTHS))))
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("Region").level("Town")))
                    .measure("X"))
            .build(), store -> {
                for (int m = 1; m <= 4; m++) {
                    store.fact("Sales").at("Time", 2025, m <= 2 ? "Q1" : "Q2", "M" + m).at("Geo", "c", "r" + m, "t" + m).value("X", 1 << (m - 1)).add();
                }
            }));

    private static final String T = "[Time].[Time]";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + ".UniqueName' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    /** Function by form: the unique name of what comes back. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "OpeningPeriod([Time].[Time].[Month], [Time].[Time].[2025])          | [Time].[Time].[2025].[Q1].[M1]",
            "ClosingPeriod([Time].[Time].[Month], [Time].[Time].[2025])          | [Time].[Time].[2025].[Q2].[M4]",
            "OpeningPeriod([Time].[Time].[Quarter], [Time].[Time].[2025].[Q2])   | [Time].[Time].[2025].[Q2]",
            "OpeningPeriod([Time].[Time].[Year], [Time].[Time].[2025].[Q2])      | ''",
            "ClosingPeriod([Geo].[Geo].Levels(0), [Geo].[Geo].[c])                | ''",
            "OpeningPeriod([Time].[Time].[2025].[Q2])                            | [Time].[Time].[2025].[Q2].[M3]",
            "ClosingPeriod([Time].[Time].[2025].[Q2])                            | [Time].[Time].[2025].[Q2].[M4]",
            "ClosingPeriod([Time].[Time].[2025].[Q2].[M4])                       | ''",
            "OpeningPeriod([Time].[Time].[Month])                                | [Time].[Time].[2025].[Q1].[M1]",
            "ClosingPeriod()                                                     | [Time].[Time].[2025].[Q2]",
            "OpeningPeriod([Geo].[Geo].[Town], [Geo].[Geo].[All Geo])            | [Geo].[Geo].[c].[r1].[t1]",
            "ClosingPeriod([Geo].[Geo].[Town], [Geo].[Geo].[All Geo])            | [Geo].[Geo].[c].[r4].[t4]",
            "OpeningPeriod([Time].[Time])                                        | [Time].[Time].[2025].[Q1]" })
    void whatComesBack(String call, String uniqueName, World world) {
        if (uniqueName.isEmpty()) {
            // the null member: its unique name is empty in MDX, as in SSAS
            assertThatMdx(world.run(asked(call))).cell(on("Measures", "Asked")).isEmpty();
        } else {
            assertThatMdx(world.run(asked(call))).cell(on("Measures", "Asked")).hasValue(uniqueName);
        }
    }

    /** A tuple with ClosingPeriod(month) shows, per row, the value of the last month below the row. */
    @Test
    void aTupleWithClosingPeriodPerRow(World world) {
        var result = world.run("WITH MEMBER [Measures].[Last] AS '([Measures].[X], ClosingPeriod(" + T + ".[Month]))' "
                + "SELECT {[Measures].[Last]} ON 0, " + T + ".[Quarter].Members ON 1 FROM [Sales]");

        assertThatMdx(result).cell(on("Time", "Q1"), on("Measures", "Last")).hasValue(2);
        assertThatMdx(result).cell(on("Time", "Q2"), on("Measures", "Last")).hasValue(8);
    }
}
