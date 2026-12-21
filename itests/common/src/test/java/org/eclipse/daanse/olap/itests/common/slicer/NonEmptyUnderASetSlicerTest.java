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
package org.eclipse.daanse.olap.itests.common.slicer;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Under a set slicer a row survives NON EMPTY as soon as one element of the set has facts for it.
 *
 * <pre>
 * Item        Q1    Q2    Q3    Q4     Line
 * └─ Kp
 *    ├─ k1     1     -     -     -     g1
 *    ├─ k2     -     -     2     -     g2
 *    ├─ k3     -     -     -     -     -
 *    └─ k4     -     -     -     3     g1
 * </pre>
 */
class NonEmptyUnderASetSlicerTest {

    private static final String ITEMS = "[Item].[Item].[Item].Members";
    private static final String LINES = "[Line].[Line].[Line].Members";
    private static final String AMOUNT = "{[Measures].[Amount]}";
    private static final String FIRST_THREE = "[Quarter].[Quarter].[Q1] : [Quarter].[Quarter].[Q3]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Item", d -> d.hierarchy(h -> h.level("Group").level("Item")))
                    .dimension("Quarter", d -> d.time().hierarchy(h -> h.level("Quarter")))
                    .dimension("Line", d -> d.hierarchy(h -> h.level("Line")))
                    .measure("Amount"))
            .build(), store -> {
                store.members("Item").add("Kp", "k1").add("Kp", "k2").add("Kp", "k3").add("Kp", "k4");
                store.members("Quarter").add("Q1").add("Q2").add("Q3").add("Q4");
                store.fact("Sales").at("Item", "Kp", "k1").at("Quarter", "Q1").at("Line", "g1")
                        .value("Amount", 1).add()
                        .fact("Sales").at("Item", "Kp", "k2").at("Quarter", "Q3").at("Line", "g2")
                        .value("Amount", 2).add()
                        .fact("Sales").at("Item", "Kp", "k4").at("Quarter", "Q4").at("Line", "g1")
                        .value("Amount", 3).add();
            }));

    private static QueryOutcome rowsOf(World world, String rowSet, String slicer) {
        return world.run("SELECT " + AMOUNT + " ON 0, " + rowSet + " ON 1 FROM [Sales] WHERE " + slicer);
    }

    @Test
    void aRowWithFactsInOneElementOfTheRangeSurvives(World world) {
        QueryOutcome run = rowsOf(world, "NON EMPTY " + ITEMS, FIRST_THREE);

        assertThatMdx(run).succeeded().rows().hasNames("k1", "k2");
        assertThatMdx(run).cell("k1", "Amount").hasValue(1);
        assertThatMdx(run).cell("k2", "Amount").hasValue(2);
    }

    @Test
    void theRowWithoutFactsAnywhereAndTheOneOutsideTheRangeBothFallAway(World world) {
        QueryOutcome all = rowsOf(world, ITEMS, FIRST_THREE);

        assertThatMdx(all).succeeded().rows().hasNames("k1", "k2", "k3", "k4");
        assertThatMdx(all).cell("k3", "Amount").isEmpty();
        assertThatMdx(all).cell("k4", "Amount").isEmpty();
    }

    @Test
    void anEnumerationOfTheSameQuartersKeepsTheSameRows(World world) {
        QueryOutcome run = rowsOf(world, "NON EMPTY " + ITEMS,
                "{[Quarter].[Quarter].[Q1], [Quarter].[Quarter].[Q3]}");

        assertThatMdx(run).succeeded().rows().hasNames("k1", "k2");
    }

    @Nested
    class WhenTheAxisCrossesTwoHierarchies {

        @Test
        void onlyThePairingsWithFactsSomewhereInTheSlicerSurvive(World world) {
            QueryOutcome run = rowsOf(world, "NonEmptyCrossJoin(" + ITEMS + ", " + LINES + ")", FIRST_THREE);

            assertThatMdx(run).succeeded().rows().hasNames("k1 / g1", "k2 / g2");
        }
    }
}
