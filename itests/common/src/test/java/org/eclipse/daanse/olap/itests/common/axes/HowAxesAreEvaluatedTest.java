/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.common.axes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.result.ResultAssertions;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * In which order the slicer and the axes are evaluated, and what an axis that refers to another sees.
 *
 * <pre>
 * Geo (All Geo) > Country DE, FR, IT;  Year (All Year) > 2023, 2024
 *   DE/2023 10, DE/2024 30, FR/2023 25, IT/2024 5
 * </pre>
 */
class HowAxesAreEvaluatedTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "DE").at("Year", "2024").value("Amount", 30).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2023").value("Amount", 25).add()
                        .fact("Sales").at("Geo", "IT").at("Year", "2024").value("Amount", 5).add());
    }

    private static List<String> rows(World world, String mdx) {
        var outcome = world.run(mdx);
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.failure().orElse(null))).axis(1).orElseThrow().uniqueNames();
    }

    @Test
    void theSlicerComesFirstAndWithoutItTheFilterReadsTheAllMember() {
        try (World world = world()) {
            assertThat(rows(world, "SELECT {[Measures].[Amount]} ON 0, Filter([Geo].[Geo].[Country].Members, "
                    + "[Measures].[Amount] > 20) ON 1 FROM [Sales] WHERE [Year].[Year].[2023]")).containsExactly("[Geo].[Geo].[FR]");
            assertThat(rows(world, "SELECT {[Measures].[Amount]} ON 0, Filter([Geo].[Geo].[Country].Members, "
                    + "[Measures].[Amount] > 20) ON 1 FROM [Sales]")).containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]");
        }
    }

    @Test
    void axesLargerThanTheResultLimitFailNamingTheLimit() {
        try (World world = world().config("resultLimit", 3)) {
            MdxAssert.that(world, "SELECT [Geo].[Geo].[Country].Members ON 0, [Year].[Year].[Year].Members ON 1 FROM [Sales]")
                    .fails().withMessageContaining("3");
        }
        try (World world = world().config("resultLimit", 0)) {
            assertThat(rows(world, "SELECT [Geo].[Geo].[Country].Members ON 0, [Year].[Year].[Year].Members ON 1 FROM [Sales]"))
                    .hasSize(2);
        }
    }

    /** Year without an All member, its default 2022 without facts; the other facts as above. */
    private static World withoutAll() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.noAllMember().level("Year")))
                .measure("Amount")).build(), store -> {
                    store.members("Year").add("2022").add("2023").add("2024");
                    store.fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 10).add()
                            .fact("Sales").at("Geo", "DE").at("Year", "2024").value("Amount", 30).add()
                            .fact("Sales").at("Geo", "FR").at("Year", "2023").value("Amount", 25).add()
                            .fact("Sales").at("Geo", "IT").at("Year", "2024").value("Amount", 5).add();
                });
    }

    /**
     * Years named on the columns: NON EMPTY and Filter on the rows look at each of them and unite the hits
     * instead of reading the default 2022, which has no facts; each cell shows its own combination.
     */
    @Test
    void theOtherAxisIsWorkedOutForEachNamedMemberOfAHierarchyWithoutAll() {
        String years = "{[Year].[Year].[2023], [Year].[Year].[2024]}";
        try (World world = withoutAll()) {
            assertThat(rows(world, "SELECT " + years + " ON 0, NON EMPTY [Geo].[Geo].[Country].Members ON 1 FROM [Sales]"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]", "[Geo].[Geo].[IT]");
            assertThat(rows(world, "SELECT " + years + " ON 0, Filter([Geo].[Geo].[Country].Members, [Measures].[Amount] > 20) "
                    + "ON 1 FROM [Sales]")).containsExactlyInAnyOrder("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]");
            var cells = world.run("SELECT " + years + " ON 0, NON EMPTY [Geo].[Geo].[Country].Members ON 1 FROM [Sales]");
            ResultAssertions.assertThatMdx(cells)
                    .cell(ResultAssertions.on("Geo", "DE"),
                            ResultAssertions.on("Year", "2023")).hasValue(10);
            ResultAssertions.assertThatMdx(cells)
                    .cell(ResultAssertions.on("Geo", "IT"),
                            ResultAssertions.on("Year", "2023")).isEmpty();
        }
    }

    /**
     * A measure in the slicer replaces the measure a NON EMPTY axis is checked with: DE has only Amount, FR
     * only Units; under Units in the slicer DE drops out and FR stays.
     */
    @Test
    void aMeasureInTheSlicerIsTheMeasureNonEmptyChecks() {
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .measure("Amount").measure("Units")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "FR").value("Units", 3).add())) {
            var outcome = world.run("SELECT NON EMPTY [Geo].[Geo].[Country].Members ON 0 FROM [Sales] WHERE [Measures].[Units]");
            assertThat(outcome.view().orElseThrow().axis(0).orElseThrow().uniqueNames()).containsExactly("[Geo].[Geo].[FR]");
            var byDefault = world.run("SELECT NON EMPTY [Geo].[Geo].[Country].Members ON 0 FROM [Sales]");
            assertThat(byDefault.view().orElseThrow().axis(0).orElseThrow().uniqueNames()).containsExactly("[Geo].[Geo].[DE]");
        }
    }

    // ---- Axis(n) (SSAS has it, Mondrian has not) -----------------------------------------------------------------

    private static List<String> columns(World world, String mdx) {
        var outcome = world.run(mdx);
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.failure().orElse(null))).axis(0).orElseThrow().uniqueNames();
    }

    /** An axis whose set asks for itself fails with a message about the cycle, in the filter or through a measure. */
    @Test
    void anAxisThatAsksForItselfIsACycle() {
        try (World world = world()) {
            for (String mdx : new String[] {
                    "SELECT {[Measures].[Amount]} ON 0, Filter([Geo].[Geo].[Country].Members, Count(Axis(1)) > 0) ON 1 FROM [Sales]",
                    "SELECT Filter([Geo].[Geo].[Country].Members, Count(Axis(0)) > 0) ON 0 FROM [Sales]",
                    "WITH MEMBER [Measures].[N] AS 'Count(Axis(1))' SELECT {[Measures].[Amount]} ON 0,"
                            + " Filter([Geo].[Geo].[Country].Members, [Measures].[N] > 0) ON 1 FROM [Sales]" }) {
                MdxAssert.that(world, mdx).fails().withMessageContaining("cyclic");
            }
        }
    }

    /** An axis that uses another sees its finished members, whether that axis stands before or after it. */
    @Test
    void anAxisThatUsesAnotherSeesItsMembersWhicheverStandsFirst() {
        try (World world = world()) {
            String years = "{[Year].[Year].[2023]}";
            // rows use the columns, which stand before them
            assertThat(rows(world, "SELECT " + years + " ON 0, Filter([Geo].[Geo].[Country].Members,"
                    + " Sum(Axis(0), [Measures].[Amount]) > 20) ON 1 FROM [Sales]")).containsExactly("[Geo].[Geo].[FR]");
            // columns use the rows, which stand after them
            assertThat(columns(world, "SELECT Filter([Year].[Year].[Year].Members, Count(Axis(1)) = 2) ON 0,"
                    + " {[Geo].[Geo].[DE], [Geo].[Geo].[FR]} ON 1 FROM [Sales]"))
                    .containsExactly("[Year].[Year].[2023]", "[Year].[Year].[2024]");
            // an index worked out, 3 - 2 is the rows
            assertThat(columns(world, "SELECT Filter([Year].[Year].[Year].Members, Count(Axis(3 - 2)) = 2) ON 0,"
                    + " {[Geo].[Geo].[DE], [Geo].[Geo].[FR]} ON 1 FROM [Sales]")).hasSize(2);
        }
    }

    /** Sum(Axis(1), m) shows the total over every row member in each cell. */
    @Test
    void aSumOverTheRowAxisIsTheSameInEveryCell() {
        try (World world = world()) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[Total] AS 'Sum(Axis(1), [Measures].[Amount])'"
                    + " SELECT {[Measures].[Total]} ON 0, {[Geo].[Geo].[DE], [Geo].[Geo].[FR]} ON 1 FROM [Sales]"))
                    .values(65, 65);
        }
    }
}
