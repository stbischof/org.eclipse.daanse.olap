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
package org.eclipse.daanse.olap.itests.function.context;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Which member a hierarchy stands on while an expression is evaluated: the axis, the slicer, a tuple in
 * the expression, the iteration of Filter and TopCount, the second hierarchy of a dimension.
 *
 * <pre>
 * Geo: [Geo].[Geo] All > Region > City;  [Geo].[Country] (no All) Country > City
 *   DE > North > Jena (10, Units 1), Erfurt (30, Units 2);  DE > South > Munich (20, Units 4);  FR > Paris (5, Units 1)
 * Time: 2023 (Jena 10, Erfurt 30), 2024 (Munich 20, Paris 5)
 * </pre>
 */
class EvaluatorContextTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d
                            .hierarchy("Geo", h -> h.allMember("All Geo").level("Region").level("City"))
                            .hierarchy("Country", h -> h.noAllMember().level("Country").level("City")))
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year")))
                    .measure("Amount").measure("Units")
                    .calculatedMember("AtNorth", "([Measures].[Amount], [Geo].[Geo].[North])", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("Ratio", "[Measures].[Amount] / [Measures].[Units]", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("Here", "[Geo].[Geo].CurrentMember.Name || \"/\" || [Geo].[Country].CurrentMember.Name", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("Loop", "[Measures].[Loop] + 1", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("Ping", "[Measures].[Pong] + 1", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("Pong", "[Measures].[Ping] + 1", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("Seven", "7", m -> m.hierarchy("[Measures]")))
            .build(), store -> {
                store.fact("Sales").at("Geo", "North", "Jena").atHierarchy("Geo", "Country", "DE", "Jena").at("Time", "2023").value("Amount", 10).value("Units", 1).add()
                        .fact("Sales").at("Geo", "North", "Erfurt").atHierarchy("Geo", "Country", "DE", "Erfurt").at("Time", "2023").value("Amount", 30).value("Units", 2).add()
                        .fact("Sales").at("Geo", "South", "Munich").atHierarchy("Geo", "Country", "DE", "Munich").at("Time", "2024").value("Amount", 20).value("Units", 4).add()
                        .fact("Sales").at("Geo", "West", "Paris").atHierarchy("Geo", "Country", "FR", "Paris").at("Time", "2024").value("Amount", 5).value("Units", 1).add();
            }));

    private static final String NORTH = "[Geo].[Geo].[North]", SOUTH = "[Geo].[Geo].[South]", WEST = "[Geo].[Geo].[West]";
    private static final String CITIES = "[Geo].[Geo].[City].Members", REGIONS = "[Geo].[Geo].[Region].Members";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    private static void value(World world, String formula, Object expected) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    // ---- 001 a tuple in the expression redirects one hierarchy, the rest of the slicer stays -----------------

    @Test
    void aTupleRedirectsOneHierarchyAndTheSlicerKeepsTheRest(World world) {
        // slicer 2023 and South: AtNorth reads North in 2023 (40), not South
        var sliced = world.run("SELECT {[Measures].[Amount], [Measures].[AtNorth]} ON 0 FROM [Sales] WHERE ([Time].[Time].[2023], " + SOUTH + ")");
        assertThatMdx(sliced).cell(on("Measures", "Amount")).isEmpty();
        assertThatMdx(sliced).cell(on("Measures", "AtNorth")).hasValue(40);
        assertThatMdx(world.run("SELECT {[Measures].[AtNorth]} ON 0, {[Time].[Time].[2024]} ON 1 FROM [Sales] WHERE " + SOUTH))
                .cell(on("Time", "2024"), on("Measures", "AtNorth")).isEmpty();
        // Filter and TopCount decide by the redirected value. Country has no All member, so the slicer names a country:
        // otherwise an axis is evaluated once per root member of such a hierarchy and the results are united, so that
        // an axis does not depend on an arbitrary default member
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, Filter(" + REGIONS + ", ([Measures].[Amount], [Time].[Time].[2023]) > 0) ON 1 FROM [Sales] WHERE ([Time].[Time].[2024], [Geo].[Country].[DE])"))
                .rows().hasNames("North");
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, TopCount(" + REGIONS + ", 1, ([Measures].[Amount], [Time].[Time].[2024])) ON 1 FROM [Sales] WHERE ([Time].[Time].[2023], [Geo].[Country].[DE])"))
                .rows().hasNames("South");
        value(world, "Count(TopCount(" + REGIONS + ", 1, ([Measures].[Amount], [Time].[Time].[2024])))", 1);
        // a tie keeps the input order
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, TopCount({" + WEST + ", " + SOUTH + ", " + NORTH + "}, 2, [Measures].[Seven]) ON 1 FROM [Sales]"))
                .rows().hasNames("West", "South");
    }

    // ---- 002 two hierarchies of one dimension ----------------------------------------------------------------

    @Test
    void eachHierarchyOfADimensionHasItsOwnMember(World world) {
        var result = world.run("SELECT {[Measures].[Here]} ON 0, {" + NORTH + "} ON 1 FROM [Sales]");
        assertThatMdx(result).cell(on("Geo", "North"), on("Measures", "Here")).hasValue("North/DE");
        assertThatMdx(world.run(asked("[Geo].[Country].CurrentMember.Name"))).cell(on("Measures", "Asked")).hasValue("DE");
        assertThatMdx(world.run(asked("[Geo].[Country].CurrentMember.Hierarchy.Name"))).cell(on("Measures", "Asked")).hasValue("Country");
        assertThatMdx(world.run(asked("[Geo].[Geo].CurrentMember.Hierarchy.Name"))).cell(on("Measures", "Asked")).hasValue("Geo");
        var crossed = world.run("SELECT {[Geo].[Country].[DE], [Geo].[Country].[FR]} ON 0, {" + NORTH + ", " + WEST + "} ON 1 FROM [Sales]");
        assertThatMdx(crossed).cell(on("Geo", "North"), on("Country", "DE")).hasValue(40);
        assertThatMdx(crossed).cell(on("Geo", "North"), on("Country", "FR")).isEmpty();
        assertThatMdx(crossed).cell(on("Geo", "West"), on("Country", "FR")).hasValue(5);
    }

    // ---- 004 CurrentMember: axis, slicer, default, iteration; dependsOn ------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "SELECT {[Measures].[Here]} ON 0, {[Geo].[Geo].[South]} ON 1 FROM [Sales]                      ; South/DE",
            "SELECT {[Measures].[Here]} ON 0 FROM [Sales] WHERE [Geo].[Geo].[West]                         ; West/FR",
            "SELECT {[Measures].[Here]} ON 0 FROM [Sales]                                                    ; All Geo/DE",
            "SELECT {[Measures].[Here]} ON 0 FROM [Sales] WHERE [Geo].[Country].[FR]                        ; All Geo/FR" })
    // Country has no All member and stays at its default DE unless Geo is set: every region lies in one country, so
    // under West it follows to FR; a country does not determine a region (DE has two), so under FR Geo stays All
    // (auto-exists, 7a, q78b)
    void currentMemberComesFromTheAxisTheSlicerOrTheDefault(String mdx, String expected, World world) {
        var result = world.run(mdx);
        assertThatMdx(result).cell(on("Measures", "Here")).hasValue(expected);
    }

    @Test
    void currentMemberFollowsTheIteration(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, Filter(" + REGIONS + ", [Geo].[Geo].CurrentMember.Name = \"South\") ON 1 FROM [Sales]")).rows().hasNames("South");
        value(world, "Count(Generate(" + CITIES + ", {[Geo].[Geo].CurrentMember.Parent}))", 3);   // Generate without ALL keeps each parent once
        value(world, "SetToStr(Generate({" + NORTH + ", " + WEST + "}, {[Geo].[Geo].CurrentMember}))", "{" + NORTH + ", " + WEST + "}");
    }

    // ---- 005 Aggregate with a measure restores the measure --------------------------------------------------------

    @Test
    void aggregateWithAMeasureLeavesTheOuterMeasureCurrent(World world) {
        // inside a calculated measure's formula the measure itself is current, as Analysis Services answers
        value(world, "[Measures].CurrentMember.Name", "Asked");
        value(world, "Aggregate({" + NORTH + "}, [Measures].[Units]) + IIf([Measures].CurrentMember.Name = \"Asked\", 100, 0)", 103);
        // reading its own value is the cycle SSAS reports as well
        assertThatMdx(world.run(asked("[Measures].CurrentMember + 1"))).cell(on("Measures", "Asked")).hasErrorContaining("Infinite loop");
        // the slicer's measure is the outer context: a probe member of another hierarchy reads it after Aggregate
        String probe = "WITH MEMBER [Geo].[Geo].[Probe] AS 'Aggregate({" + NORTH + "}, [Measures].[Units]) + IIf([Measures].CurrentMember.Name = \"Units\", 100, 0)' "
                + "SELECT {[Geo].[Geo].[Probe]} ON 0 FROM [Sales] WHERE ";
        assertThatMdx(world.run(probe + "[Measures].[Units]")).cell(on("Geo", "Probe")).hasValue(103);
        assertThatMdx(world.run(probe + "[Measures].[Amount]")).cell(on("Geo", "Probe")).hasValue(3);
    }

    // ---- 007 NonEmptyCrossJoin in a calculated measure replaces exactly its hierarchies' context -------------------

    @Test
    void nonEmptyCrossJoinReplacesOnlyItsOwnHierarchies(World world) {
        // the input's hierarchy replaces the row's context even at another level: a Region row counts all cities;
        // a hierarchy that is no input (Time) keeps its row context
        String count = "Count(NonEmptyCrossJoin(" + CITIES + ", {[Geo].[Country].[DE]}))";
        var byRegion = world.run("WITH MEMBER [Measures].[N] AS '" + count + "' SELECT {[Measures].[N]} ON 0, {[Geo].[Geo].[All Geo], " + NORTH + "} ON 1 FROM [Sales]");
        assertThatMdx(byRegion).cell(on("Geo", "All Geo"), on("Measures", "N")).hasValue(3);
        assertThatMdx(byRegion).cell(on("Geo", "North"), on("Measures", "N")).hasValue(3);
        var byYear = world.run("WITH MEMBER [Measures].[N] AS '" + count + "' SELECT {[Measures].[N]} ON 0, {[Time].[Time].[All Time], [Time].[Time].[2023], [Time].[Time].[2024]} ON 1 FROM [Sales]");
        assertThatMdx(byYear).cell(on("Time", "All Time"), on("Measures", "N")).hasValue(3);
        assertThatMdx(byYear).cell(on("Time", "2023"), on("Measures", "N")).hasValue(2);
        assertThatMdx(byYear).cell(on("Time", "2024"), on("Measures", "N")).hasValue(1);
        // Country has no All: a fixed member of it in the input replaces the row's Country context
        var byCountry = world.run("WITH MEMBER [Measures].[N] AS 'Count(NonEmptyCrossJoin({[Geo].[Country].[FR]}, [Time].[Time].[Year].Members))' "
                + "SELECT {[Measures].[N]} ON 0, {[Geo].[Country].[DE]} ON 1 FROM [Sales]");
        assertThatMdx(byCountry).cell(on("Country", "DE"), on("Measures", "N")).hasValue(1);
        // a named set and the same set inline count alike; equal values share a rank
        var ranked = world.run("WITH SET [Pairs] AS 'NonEmptyCrossJoin(" + REGIONS + ", [Time].[Time].[Year].Members)' "
                + "MEMBER [Measures].[Named] AS 'Count([Pairs])' MEMBER [Measures].[Inline] AS 'Count(NonEmptyCrossJoin(" + REGIONS + ", [Time].[Time].[Year].Members))' "
                + "MEMBER [Measures].[R] AS 'Rank(([Geo].[Geo].CurrentMember, [Time].[Time].CurrentMember), [Pairs], [Measures].[Seven])' "
                + "SELECT {[Measures].[Named], [Measures].[Inline], [Measures].[R]} ON 0, [Pairs] ON 1 FROM [Sales]");
        assertThatMdx(ranked).cell(on("Geo", "North"), on("Time", "2023"), on("Measures", "Named")).hasValue(3);
        assertThatMdx(ranked).cell(on("Geo", "North"), on("Time", "2023"), on("Measures", "Inline")).hasValue(3);
        assertThatMdx(ranked).cell(on("Geo", "North"), on("Time", "2023"), on("Measures", "R")).hasValue(1);
        assertThatMdx(ranked).cell(on("Geo", "West"), on("Time", "2024"), on("Measures", "R")).hasValue(1);
    }

    // ---- 008 a loop between calculated members ---------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = { "[Measures].[Loop]", "[Measures].[Ping]" })
    void aLoopIsAnErrorCellNamingTheLoop(String measure, World world) {
        String name = measure.substring(measure.lastIndexOf('[') + 1, measure.length() - 1);
        var cell = assertThatMdx(world.run("SELECT {" + measure + "} ON 0 FROM [Sales]")).cell(on("Measures", name));
        cell.isError();
        cell.hasErrorContaining(name);
        cell.satisfies(view -> Assertions.assertTrue(view.formattedValue().startsWith("#ERR"), view.formattedValue()));
    }

    // ---- 012 many hierarchies: constants stay constant ----------------------------------------------------------------

    @Test
    void constantMeasuresDoNotDependOnTheNumberOfHierarchies() {
        var builder = Olap.catalog("Wide");
        builder.cube("Wide", c -> {
            for (int i = 0; i < 40; i++) {
                c.dimension("D" + i, d -> d.hierarchy(h -> h.allMember("All").level("L")));
            }
            c.measure("M").calculatedMember("One", "1", m -> m.hierarchy("[Measures]")).calculatedMember("Two", "[Measures].[One] + 1", m -> m.hierarchy("[Measures]"));
        });
        try (World wide = World.of(builder.build(), store -> store.fact("Wide").at("D0", "x").value("M", 1).add())) {
            var result = wide.run("SELECT {[Measures].[One], [Measures].[Two]} ON 0, {[D0].[D0].[x]} ON 1 FROM [Wide]");
            assertThatMdx(result).cell(on("D0", "x"), on("Measures", "One")).hasValue(1);
            assertThatMdx(result).cell(on("D0", "x"), on("Measures", "Two")).hasValue(2);
        }
    }

    // ---- 013 a measure at a hierarchy its base cube does not know --------------------------------------------------------

    /**
     * A measure of a base cube at a hierarchy that cube does not know: empty when the switch ignores it,
     * empty too when the cube usage does not lift unrelated hierarchies to All, the All value when it does --
     * the default of Analysis Services, IgnoreUnrelatedDimensions.
     */
    @ParameterizedTest
    @CsvSource({ "true, false, ", "false, false, ", "false, true, 100.0" })
    void aMeasureAtAForeignHierarchyFollowsTheSwitch(boolean ignore, boolean liftUnrelated, Double expected) {
        var catalog = Olap.catalog("Two")
                .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All").level("City"))).measure("Amount"))
                .cube("Stock", c -> c.dimension("Item", d -> d.hierarchy(h -> h.allMember("All").level("Item"))).measure("OnHand"))
                .virtualCube("Both", c -> c.cube("Sales").cube("Stock", liftUnrelated).measure("Sales", "Amount").measure("Stock", "OnHand"))
                .build();
        try (World two = World.of(catalog, store -> store.fact("Sales").at("Geo", "Jena").value("Amount", 10).add()
                .fact("Stock").at("Item", "Cup").value("OnHand", 100).add()).config("ignoreMeasureForNonJoiningDimension", ignore)) {
            var cell = assertThatMdx(two.run("SELECT {[Measures].[OnHand]} ON 0, {[Geo].[Geo].[Jena]} ON 1 FROM [Both]")).cell(on("Geo", "Jena"), on("Measures", "OnHand"));
            if (expected == null) {
                cell.isEmpty();
            } else {
                cell.hasValue(expected);
            }
        }
    }
}
