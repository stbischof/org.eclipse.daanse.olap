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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.metadata;

import static org.eclipse.daanse.olap.metadata.FindingAssert.assertThatModel;

import java.util.Arrays;

import org.eclipse.daanse.olap.metadata.model.ActionDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.junit.jupiter.api.Test;

/**
 * The model check names every broken drill-through action at once and with its path: two defaults, one
 * name twice, a return that is no level, level property or stored measure, a calculated measure, a null.
 */
class ActionsInTheModelCheckTest {

    private static final String SALES = "catalog Shop / cube Sales";

    @Test
    void everyBrokenActionIsNamedWithItsPath() {
        assertThatModel(() -> Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("H", d -> d.hierarchy(h -> h.level("L", l -> l.property("P",
                        ValueKind.STRING))))
                .measure("M")
                .calculatedMember("C", "[Measures].[M] * 2")
                .drillThrough("one", true, "[H].[H].[L]", "[H].[H].[L].[P]", "[Measures].[M]")
                .drillThrough("two", true, "[H].[H].[L]")
                .drillThrough("d", false, "[H].[H].[L]")
                .drillThrough("D", false, "[H].[H].[L]")
                .drillThrough("nix", false, "[H].[H].[Nix]")
                .drillThrough("calc", false, "[Measures].[C]")
                .drillThrough("nulls", false, Arrays.asList("[H].[H].[L]", null).toArray(String[]::new)))
                .build())
                .fails()
                .withProblem(DescriptionRules.M048, SALES, "has 2 default drill-through actions")
                .withProblem(DescriptionRules.M028, SALES, "has more than one action named D")
                .withProblem(DescriptionRules.M052, SALES + " / action nix",
                        "returns [H].[H].[Nix], which is no level, level property or stored measure")
                .withProblem(DescriptionRules.M051, SALES + " / action calc",
                        "returns the calculated measure [Measures].[C]")
                .withProblem(DescriptionRules.M050, SALES + " / action nulls", "returns a null entry");
    }

    /**
     * A drill-through offered on the cells of a measure group: one default per group, as a sample
     * project has one per group; the group is one of the cube's, the measures it returns are the
     * group's, and its bound on the rows is positive.
     */
    @Test
    void aDrillThroughOnTheCellsOfAGroupNamesAGroupOfTheCubeAndReturnsItsMeasures() {
        assertThatModel(() -> Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("H", d -> d.hierarchy(h -> h.level("L")))
                .measure("Web", "I", m -> { })
                .measure("Agent", "R", m -> { })
                .drillThrough("internet", a -> a.asDefault().onMeasureGroup("Web").returns("[Measures].[I]"))
                .drillThrough("reseller", a -> a.asDefault().onMeasureGroup("Agent").returns("[Measures].[R]"))
                .drillThrough("everywhere", a -> a.asDefault().returns("[H].[H].[L]").maximumRows(50)))
                .build())
                .isValid();
        assertThatModel(() -> Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("H", d -> d.hierarchy(h -> h.level("L")))
                .measure("Web", "I", m -> { })
                .measure("Agent", "R", m -> { })
                .drillThrough("one", a -> a.asDefault().onMeasureGroup("Web").returns("[Measures].[I]"))
                .drillThrough("two", a -> a.asDefault().onMeasureGroup("Web").returns("[H].[H].[L]"))
                .drillThrough("mixed", a -> a.onMeasureGroup("Web").returns("[Measures].[R]"))
                .drillThrough("nowhere", a -> a.onMeasureGroup("Stock").returns("[H].[H].[L]"))
                .drillThrough("none", a -> a.returns("[H].[H].[L]").maximumRows(0)))
                .build())
                .fails()
                .withProblem(DescriptionRules.M048, SALES,
                        "has 2 default drill-through actions on the cells of measure group Web")
                .withProblem(DescriptionRules.M055, SALES + " / action mixed",
                        "returns [Measures].[R] of another measure group than Web")
                .withProblem(DescriptionRules.M054, SALES + " / action nowhere",
                        "measure group Stock, which the cube does not have")
                .withProblem(DescriptionRules.M053, SALES + " / action none", "returns at most 0 rows");
    }

    /** An action offered on several levels names each of them. */
    @Test
    void anActionOnSeveralTargetsNamesEachOfThem() {
        assertThatModel(() -> Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("H", d -> d.hierarchy(h -> h.level("L")))
                .measure("M")
                .standardAction("Map", a -> a.on(ActionDef.TargetType.LEVEL_MEMBERS,
                        "[H].[H].[L]", " ").url("\"x\"")))
                .build())
                .fails()
                .withProblem(DescriptionRules.M062, SALES + " / action Map",
                        "is offered on a LEVEL_MEMBERS it does not name");
    }

    @Test
    void aLevelItsPropertyAndAStoredMeasureAreFineInAnySpelling() {
        assertThatModel(() -> Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("H", d -> d.hierarchy(h -> h.level("L", l -> l.property("P",
                        ValueKind.STRING))))
                .measure("M")
                .drillThrough("ok", true, "[h].[H].[l]", "[H].[H].[L].[p]", "[measures].[m]"))
                .build())
                .isValid();
    }

    /** A drill-through that computes its caption needs one, as a standard action does (P0.5 b). */
    @Test
    void aDrillThroughThatComputesItsCaptionNeedsOne() {
        assertThatModel(() -> Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("H", d -> d.hierarchy(h -> h.level("L")))
                .measure("M")
                .drillThrough("rows", a -> a.returns("[H].[H].[L]").captionMdx(null))
                .drillThrough("fine", a -> a.returns("[H].[H].[L]").captionMdx("\"Rows of \" + [H].CurrentMember.Name")
                        .when("[Measures].[M] > 0")
                        .invocation(ActionDef.Invocation.ON_OPEN)))
                .build())
                .fails()
                .withProblem(DescriptionRules.M063, SALES + " / action rows",
                        "computes its caption with MDX but has none");
    }
}
