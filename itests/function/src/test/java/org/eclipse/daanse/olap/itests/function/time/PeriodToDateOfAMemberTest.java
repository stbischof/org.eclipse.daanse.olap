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
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Ytd, Qtd, Mtd and Wtd of a member give the members of its level from the start of the period up to it, in
 * hierarchy order; a member on the period's level gives itself; one above it, or a null member from an
 * expression, gives the empty set without an error (a member of another time hierarchy).
 *
 * <pre>
 * Time: 2025 > Q1 {M1, M2, M3}, Q2 {M4, M5, M6}; one week under each month, W1..W6     Weeks: 2025 > W1..W6
 * </pre>
 */
class PeriodToDateOfAMemberTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Time", d -> d.time()
                            .hierarchy("Time", h -> h.noAllMember().level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                                    .level("Quarter", l -> l.kind(LevelKind.TIME_QUARTERS)).level("Month", l -> l.kind(LevelKind.TIME_MONTHS))
                                    .level("Week", l -> l.kind(LevelKind.TIME_WEEKS)))
                            .hierarchy("Weeks", h -> h.noAllMember().level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                                    .level("Week", l -> l.kind(LevelKind.TIME_WEEKS))))
                    .measure("X"))
            .build(), store -> {
                for (int m = 1; m <= 6; m++) {
                    store.fact("Sales").at("Time", 2025, m <= 3 ? "Q1" : "Q2", "M" + m, "W" + m).atHierarchy("Time", "Weeks", 2025, "W" + m).value("X", m).add();
                }
            }));

    private static final String T = "[Time].[Time]";

    private static String rows(String set) {
        return "SELECT {[Measures].[X]} ON 0, " + set + " ON 1 FROM [Sales]";
    }

    /** Function by level: the members from the start of the period up to the member, in order. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Ytd([Time].[Time].[2025].[Q2].[M5])              | M1,M2,M3,M4,M5",
            "Ytd([Time].[Time].[2025].[Q2])                   | Q1,Q2",
            "Ytd([Time].[Time].[2025])                        | 2025",
            "Qtd([Time].[Time].[2025].[Q2].[M5])              | M4,M5",
            "Qtd([Time].[Time].[2025].[Q2])                   | Q2",
            "Mtd([Time].[Time].[2025].[Q2].[M5].[W5])         | W5",
            "Mtd([Time].[Time].[2025].[Q2].[M5])              | M5",
            "Wtd([Time].[Time].[2025].[Q2].[M5].[W5])         | W5" })
    void fromTheStartOfThePeriodUpToTheMember(String call, String names, World world) {
        assertThatMdx(world.run(rows(call))).rows().hasNames(names.split(","));
    }

    /** A member above the period's level, or null: the empty set, no error. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Qtd([Time].[Time].[2025])",
            "Mtd([Time].[Time].[2025].[Q1])",
            "Ytd([Time].[Time].[2025].[Q2].[M6].NextMember)" })
    void aboveThePeriodOrNullIsEmpty(String call, World world) {
        assertThatMdx(world.run(rows(call))).rows().isEmpty();
    }
}
