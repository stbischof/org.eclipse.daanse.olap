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
package org.eclipse.daanse.olap.itests.function.tuples;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The forms of a cross join and of a set read from text.
 *
 * <pre>
 * Geo (All Geo) > Country DE, FR;  Year (All Year) > 2023, 2024;  Amount, Units
 *   DE/2023 Amount 10, FR/2024 Units 3
 * </pre>
 */
class CrossJoinFormsTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount").measure("Units")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2024").value("Units", 3).add());
    }

    private static List<String> columns(World world, String set) {
        var outcome = world.run("SELECT " + set + " ON 0 FROM [Sales]");
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.failure().orElse(null))).axis(0).orElseThrow()
                .uniqueNames();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "function ; CrossJoin([Geo].[Geo].[Country].Members, [Year].[Year].[Year].Members)",
            "operator ; [Geo].[Geo].[Country].Members * [Year].[Year].[Year].Members",
            "braces   ; {[Geo].[Geo].[Country].Members * [Year].[Year].[Year].Members}" })
    void everyFormGivesTheSameFlatSetOfTuples(String form, String set) {
        try (World world = world()) {
            assertThat(columns(world, set)).as(form).hasSize(4);
        }
    }

    @Test
    void nonEmptyKeepsAnElementThatHasFactsForAnyMeasureOfTheQuery() {
        try (World world = world()) {
            var outcome = world.run("SELECT NON EMPTY CrossJoin([Geo].[Geo].[Country].Members, {[Measures].[Amount], [Measures].[Units]}) ON 0 FROM [Sales]");
            assertThat(outcome.view().orElseThrow().axis(0).orElseThrow().size()).isEqualTo(2);
        }
    }

    /**
     * A measure only referenced by a calculated measure of the query counts too: the reduction before the
     * crossjoin (forced with crossJoinOptimizerSize 0) keeps FR and 2024 for Units, and the result is the one
     * without the reduction.
     */
    @Test
    void nonEmptyKeepsAnElementThatHasFactsForAMeasureACalculatedMeasureReads() {
        String mdx = "WITH MEMBER [Measures].[Twice] AS '[Measures].[Units] * 2'"
                + " SELECT {[Measures].[Twice]} ON 0,"
                + " NON EMPTY CrossJoin([Geo].[Geo].[Country].Members, [Year].[Year].[Year].Members) ON 1 FROM [Sales]";
        try (World reduced = world().config("crossJoinOptimizerSize", 0);
                World whole = world().config("crossJoinOptimizerSize", 1_000_000)) {
            List<String> rowsReduced = reduced.run(mdx).view().orElseThrow().axis(1).orElseThrow().uniqueNames();
            List<String> rowsWhole = whole.run(mdx).view().orElseThrow().axis(1).orElseThrow().uniqueNames();
            assertThat(rowsReduced).containsExactly("[Geo].[Geo].[FR] / [Year].[Year].[2024]");
            assertThat(rowsReduced).isEqualTo(rowsWhole);
        }
    }

    @Test
    void aCrossJoinOverTheLimitNamesLimitAndSize() {
        try (World world = world().config("resultLimit", 3)) {
            MdxAssert.that(world, "SELECT CrossJoin([Geo].[Geo].[Country].Members, [Year].[Year].[Year].Members) ON 0 FROM [Sales]")
                    .fails().withMessageContaining("(4)").withMessageContaining("(3)");
        }
    }

    @Test
    void strToSetReadsTheTuplesOfItsTextInOrder() {
        try (World world = world()) {
            assertThat(columns(world, "StrToSet(\"{([Geo].[Geo].[FR], [Year].[Year].[2024]), ([Geo].[Geo].[DE], [Year].[Year].[2023])}\", "
                    + "[Geo].[Geo], [Year].[Year])")).hasSize(2);
        }
    }

    /** The same hierarchy named twice is refused naming the hierarchy a tuple would hold twice. */
    @Test
    void strToSetWithTheSameHierarchyTwiceIsRefused() {
        try (World world = world()) {
            var outcome = world.run("SELECT StrToSet(\"{([Geo].[Geo].[FR], [Geo].[Geo].[DE])}\", [Geo].[Geo], [Geo].[Geo]) ON 0 FROM [Sales]");
            assertThat(outcome.succeeded()).as(outcome.toString()).isFalse();
            assertThat(outcome.describeFailure()).doesNotContain("Failed to parse").contains("[Geo].[Geo]")
                    .containsIgnoringCase("more than one member");
        }
    }
}
