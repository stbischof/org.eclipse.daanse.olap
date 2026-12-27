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
package org.eclipse.daanse.olap.itests.provider.script;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import java.util.function.ToDoubleFunction;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ScriptCommandDef.CellProperty;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.junit.jupiter.api.Test;

/**
 * The cells of a scope take the value of the assignment with the last pass that covers them, worked out with the
 * passes before it (Analysis Services' MDX script): the quota of 2013 is
 * the sales times 1.35, plus one by a second assignment that reads the first; a tuple takes a constant.
 */
class AScriptAssignsTheCellsOfItsScopeTest {

    private static World planned() {
        return World.of(Olap.catalog("Plan")
                .cube("Plan", c -> c
                        .dimension("Period", d -> d.hierarchy(h -> h.allMember("All Periods").level("Year")
                                .level("Quarter")))
                        .measure("Quota")
                        .measure("Sales")
                        .script(s -> s
                                .scope(List.of("[Period].[Period].[2013].Children", "[Measures].[Quota]"), b -> b
                                        .assign("[Measures].[Sales] * 1.35")
                                        .assign("[Measures].CurrentMember + 1"))
                                .assign(List.of("[Period].[Period].[2012].[Q1]", "[Measures].[Quota]"),
                                        CellProperty.VALUE, "\"NA\"")))
                .build(), store -> {
                    String[][] facts = { { "2012", "Q1", "100", "10" }, { "2012", "Q2", "200", "20" },
                            { "2013", "Q1", "300", "30" }, { "2013", "Q2", "400", "40" } };
                    for (String[] fact : facts) {
                        store.fact("Plan").at("Period", fact[0], fact[1]).value("Quota", Double.parseDouble(fact[2]))
                                .value("Sales", Double.parseDouble(fact[3])).add();
                    }
                });
    }

    private static Object cell(World world, String measure, String period) {
        return world.run("SELECT {[Measures].[" + measure + "]} ON 0 FROM [Plan] WHERE [Period].[Period]." + period)
                .view().orElseThrow().cell(Coord.of(0)).orElseThrow().value();
    }

    private static double number(World world, String measure, String period) {
        return ((Number) cell(world, measure, period)).doubleValue();
    }

    @Test
    void theCellsOfTheScopeTakeTheLastAssignmentWorkedOutWithTheFirst() {
        try (World world = planned()) {
            assertThat(number(world, "Quota", "[2013].[Q1]")).isCloseTo(30 * 1.35 + 1, within(1e-9));
            assertThat(number(world, "Quota", "[2013].[Q2]")).isCloseTo(40 * 1.35 + 1, within(1e-9));
        }
    }

    @Test
    void aCellOutsideTheScopeIsWhatItsFactsSay() {
        try (World world = planned()) {
            assertThat(number(world, "Quota", "[2012].[Q2]")).isCloseTo(200, within(1e-9));
            // another measure of the same quarter
            assertThat(number(world, "Sales", "[2013].[Q1]")).isCloseTo(30, within(1e-9));
        }
    }

    /**
     * Assigned quarters sum up into their year: 2013 is the sum of the two assigned quarters, not of the facts
     * (Analysis Services: F2013 of the quota is the sum of its assigned quarters).
     */
    @Test
    void theAssignedQuartersSumUpIntoTheirYear() {
        try (World world = planned()) {
            assertThat(number(world, "Quota", "[2013]")).isCloseTo(30 * 1.35 + 1 + 40 * 1.35 + 1, within(1e-9));
        }
    }

    /**
     * A scope over the quarters of one year of the year attribute ({@code [Date].[Fiscal Year].&[2013]} with
     * {@code [Date].[Fiscal].[Fiscal Quarter].Members}): the year attribute stands at the year, the quarters
     * of the calendar hierarchy at All. That cell is no quarter -- the year shares rows with two of them --
     * so the script does not assign it, it sums up the quarters below it; and of the calendar years only the
     * one in rows with the year attribute counts, as Analysis Services answers it.
     */
    @Test
    void aYearOfTheAttributeSumsTheQuartersTheScopeAssigns() {
        try (World world = World.of(Olap.catalog("Plan")
                .cube("Plan", c -> c
                        .dimension("Date", d -> d
                                .hierarchy("Calendar", h -> h.allMember("All Periods").level("Year").level("Quarter"))
                                .hierarchy("Year", h -> h.allMember("All Years").level("Year")))
                        .measure("Quota")
                        .script(s -> s.scope(List.of("[Date].[Year].[2013]", "[Date].[Calendar].[Quarter].Members",
                                "[Measures].[Quota]"), b -> b.assign("1"))))
                .build(), store -> {
                    String[][] facts = { { "2012", "Q1", "100" }, { "2012", "Q2", "200" }, { "2013", "Q1", "300" },
                            { "2013", "Q2", "400" } };
                    for (String[] fact : facts) {
                        store.fact("Plan").atHierarchy("Date", "Calendar", fact[0], fact[1])
                                .atHierarchy("Date", "Year", fact[0]).value("Quota", Double.parseDouble(fact[2])).add();
                    }
                })) {
            ToDoubleFunction<String> at = slicer -> ((Number) world
                    .run("SELECT {[Measures].[Quota]} ON 0 FROM [Plan] WHERE " + slicer).view().orElseThrow()
                    .cell(Coord.of(0)).orElseThrow().value()).doubleValue();
            assertThat(at.applyAsDouble("[Date].[Calendar].[2013].[Q1]")).isCloseTo(1, within(1e-9));
            assertThat(at.applyAsDouble("[Date].[Calendar].[2013]")).isCloseTo(2, within(1e-9));
            assertThat(at.applyAsDouble("[Date].[Year].[2013]")).isCloseTo(2, within(1e-9));
            assertThat(at.applyAsDouble("[Date].[Year].[2012]")).isCloseTo(300, within(1e-9));
            assertThat(at.applyAsDouble("[Date].[Calendar].[All Periods]")).isCloseTo(302, within(1e-9));
        }
    }

    /**
     * A freeze keeps the quarters at the value they have before the months are assigned: without it a quarter
     * would be the sum of its assigned months.
     */
    @Test
    void aFrozenQuarterKeepsItsValueWhenItsMonthsAreAssigned() {
        try (World world = World.of(Olap.catalog("Plan")
                .cube("Plan", c -> c
                        .dimension("Period", d -> d.hierarchy(h -> h.allMember("All Periods").level("Year")
                                .level("Quarter").level("Month")))
                        .measure("Quota")
                        .script(s -> s
                                .scope(List.of("[Period].[Period].[2013].Children", "[Measures].[Quota]"), b -> b
                                        .assign("100")
                                        .freeze(List.of())
                                        .scope(List.of("Descendants([Period].[Period].[2013], [Period].[Period].[Month])"),
                                                m -> m.assign("1")))))
                .build(), store -> {
                    String[][] facts = { { "Q1", "M1" }, { "Q1", "M2" }, { "Q1", "M3" }, { "Q2", "M4" } };
                    for (String[] fact : facts) {
                        store.fact("Plan").at("Period", "2013", fact[0], fact[1]).value("Quota", 7).add();
                    }
                })) {
            assertThat(number(world, "Quota", "[2013].[Q1].[M1]")).isCloseTo(1, within(1e-9));
            assertThat(number(world, "Quota", "[2013].[Q1]")).isCloseTo(100, within(1e-9));
            assertThat(number(world, "Quota", "[2013]")).isCloseTo(200, within(1e-9));
        }
    }

    /**
     * A measure of a group the dimension is unrelated to sums nothing up over it: its year stands as every
     * member of the dimension does, at the facts of the group.
     */
    @Test
    void aMeasureTheDimensionIsUnrelatedToSumsNothingUp() {
        try (World world = World.of(Olap.catalog("Plan")
                .cube("Plan", c -> c
                        .dimension("Period", d -> d.hierarchy(h -> h.allMember("All Periods").level("Year")
                                .level("Quarter")))
                        .dimension("Region", d -> d.hierarchy(h -> h.level("Region")))
                        .measureGroup("Ledger", g -> g.dimension("Period").dimension("Region").factSet("ledger"))
                        .measure("Ledger", "Sales", m -> {
                        })
                        .measureGroup("Target", g -> g.dimension("Region").factSet("target"))
                        .measure("Target", "Goal", m -> {
                        })
                        .script(s -> s.scope(List.of("[Period].[Period].[2013].Children", "[Measures].[Goal]"),
                                b -> b.assign("1"))))
                .build(), store -> {
                    store.fact("ledger").at("Period", "2013", "Q1").at("Region", "North").value("Sales", 10).add();
                    store.fact("ledger").at("Period", "2013", "Q2").at("Region", "North").value("Sales", 20).add();
                    store.fact("target").at("Region", "North").value("Goal", 500).add();
                })) {
            assertThat(number(world, "Goal", "[2013].[Q1]")).isCloseTo(1, within(1e-9));
            Object year = world.run("SELECT {[Measures].[Goal]} ON 0 FROM [Plan] WHERE [Period].[Period].[2013]")
                    .view().orElseThrow().cell(Coord.of(0)).orElseThrow().value();
            assertThat(((Number) year).doubleValue()).isCloseTo(500, within(1e-9));
        }
    }

    /**
     * Cells an assignment gives a value are not empty, facts or none: the quarters of 2014, which have no facts, stand
     * under NON EMPTY (Analysis Services: the months below the granularity of the quota have values).
     */
    @Test
    void assignedCellsWithoutFactsAreNotEmpty() {
        try (World world = World.of(Olap.catalog("Plan")
                .cube("Plan", c -> c
                        .dimension("Period", d -> d.hierarchy(h -> h.allMember("All Periods").level("Year")
                                .level("Quarter")))
                        .measure("Quota")
                        .script(s -> s.scope(List.of("[Period].[Period].[2014].Children", "[Measures].[Quota]"),
                                b -> b.assign("7"))))
                .build(), store -> {
                    store.members("Period").addPath(MemberSpec.of("2014"),
                            MemberSpec.of("Q1"));
                    store.fact("Plan").at("Period", "2013", "Q1").value("Quota", 10).add();
                })) {
            var view = world.run("SELECT {[Measures].[Quota]} ON 0, NON EMPTY [Period].[Period].[Quarter].Members ON 1"
                    + " FROM [Plan]").view().orElseThrow();
            assertThat(view.axis(1).orElseThrow().positions()).hasSize(2);
            assertThat(number(world, "Quota", "[2014]")).isCloseTo(7, within(1e-9));
        }
    }

    @Test
    void aTupleTakesAConstant() {
        try (World world = planned()) {
            assertThat(cell(world, "Quota", "[2012].[Q1]")).isEqualTo("NA");
        }
    }
}
