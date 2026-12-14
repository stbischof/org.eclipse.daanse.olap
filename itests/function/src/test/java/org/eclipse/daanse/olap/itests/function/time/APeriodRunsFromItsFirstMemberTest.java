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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * PeriodsToDate, Ytd and Qtd run from the first member of the period on the level of the member they are asked for.
 */
class APeriodRunsFromItsFirstMemberTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .description("A shop that sold in every month of 2024 from January to July.")
            .cube("Sales", c -> c.description("What the shop sold, by month.")
                    .dimension("Time", d -> d.time().description("Year, quarter and month of a sale.")
                            .hierarchy(h -> h.noAllMember()
                    .level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                    .level("Quarter", l -> l.kind(LevelKind.TIME_QUARTERS))
                    .level("Month", l -> l.kind(LevelKind.TIME_MONTHS))))
                    .measure("Amount", m -> m.description("The amount sold, one in each month.")))
            .build(), store -> {
                String[][] months = { { "Q1", "01" }, { "Q1", "02" }, { "Q1", "03" }, { "Q2", "04" }, { "Q2", "05" },
                        { "Q2", "06" }, { "Q3", "07" } };
                for (String[] month : months) {
                    store.fact("Sales").at("Time", "2024", month[0], month[1]).value("Amount", 1).add();
                }
            });

    @AfterAll
    static void close() {
        SHOP.close();
    }

    private static List<String> names(String set) {
        Result result = SHOP.connection().execute(SHOP.connection().parseQuery(
                "SELECT " + set + " ON 0 FROM [Sales]"));
        return result.getAxes()[0].getPositions().stream().map(p -> p.get(0)).map(Member::getName).toList();
    }

    @Test
    void theYearToTheThirdQuarter() {
        assertThat(names("PeriodsToDate([Time].[Time].[Year], [Time].[Time].[2024].[Q3])"))
                .containsExactly("Q1", "Q2", "Q3");
        assertThat(names("Ytd([Time].[Time].[2024].[Q3])")).containsExactly("Q1", "Q2", "Q3");
    }

    @Test
    void theQuarterToMay() {
        assertThat(names("Qtd([Time].[Time].[2024].[Q2].[05])")).containsExactly("04", "05");
    }

    @Test
    void aPeriodBelowTheMemberIsEmpty() {
        assertThat(names("PeriodsToDate([Time].[Time].[Quarter], [Time].[Time].[2024])")).isEmpty();
    }
}
