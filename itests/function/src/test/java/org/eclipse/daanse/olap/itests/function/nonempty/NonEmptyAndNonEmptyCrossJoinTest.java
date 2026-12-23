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
package org.eclipse.daanse.olap.itests.function.nonempty;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * NonEmptyCrossJoin keeps the tuples of the crossjoin that have a value, NonEmpty the tuples of its first set
 * that have a value with some element of the second; both read the context of the cell they stand in.
 *
 * <pre>
 * DE/p1/2023 1, FR/p2/2024 2, IT without facts
 * </pre>
 */
class NonEmptyAndNonEmptyCrossJoinTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount")).build(), store -> {
                    store.fact("Sales").at("Geo", "DE").at("Product", "p1").at("Year", "2023").value("Amount", 1).add()
                            .fact("Sales").at("Geo", "FR").at("Product", "p2").at("Year", "2024").value("Amount", 2).add();
                    store.members("Geo").addPath(MemberSpec.of("IT"));
                });
    }

    private static final String COUNTRIES = "[Geo].[Geo].[Country].Members";
    private static final String PRODUCTS = "[Product].[Product].[Product].Members";

    private static List<String> rows(World world, String set, String slicer) {
        var outcome = world.run("SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]" + slicer);
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure())).axis(1).orElseThrow()
                .uniqueNames();
    }

    @Test
    void nonEmptyCrossJoinKeepsTheTuplesWithAValueInTheOrderOfTheInput() {
        try (World world = world()) {
            assertThat(rows(world, "NonEmptyCrossJoin(" + COUNTRIES + ", " + PRODUCTS + ")", "")).containsExactly(
                    "[Geo].[Geo].[DE] / [Product].[Product].[p1]", "[Geo].[Geo].[FR] / [Product].[Product].[p2]");
        }
    }

    @Test
    void nonEmptyKeepsTheTuplesOfTheFirstSetWithAValueBesideSomeElementOfTheSecond() {
        try (World world = world()) {
            assertThat(rows(world, "NonEmpty(" + COUNTRIES + ", " + PRODUCTS + ")", ""))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]");
        }
    }

    @Test
    void aSubsetWrittenOutGivesTheValuesOfTheFullSet() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, NonEmptyCrossJoin({[Geo].[Geo].[FR]},"
                    + " {[Product].[Product].[p2]}) ON 1 FROM [Sales]");
            assertThatMdx(run).cell(on("Geo", "FR"), on("Product", "p2"), on("Measures", "Amount")).hasNumber(2);
        }
    }

    @Test
    void anEmptyFirstSetGivesAnEmptySetThatStillJoinsLikeATupleSet() {
        try (World world = world()) {
            String empty = "Filter(" + COUNTRIES + ", 1 = 0)";
            assertThat(rows(world, "NonEmptyCrossJoin(" + empty + ", " + PRODUCTS + ")", "")).isEmpty();
            assertThat(rows(world, "CrossJoin(NonEmptyCrossJoin(" + empty + ", " + PRODUCTS + "),"
                    + " [Year].[Year].[Year].Members)", "")).isEmpty();
            assertThat(rows(world, "NonEmpty(" + empty + ", " + PRODUCTS + ")", "")).isEmpty();
        }
    }

    @Test
    void bothFollowTheSlicerAndTheColumnOfTheCell() {
        try (World world = world()) {
            assertThat(rows(world, "NonEmpty(" + COUNTRIES + ", " + PRODUCTS + ")", " WHERE [Year].[Year].[2024]"))
                    .containsExactly("[Geo].[Geo].[FR]");
            assertThat(rows(world, "NonEmptyCrossJoin(" + COUNTRIES + ", " + PRODUCTS + ")",
                    " WHERE [Year].[Year].[2023]")).containsExactly("[Geo].[Geo].[DE] / [Product].[Product].[p1]");
            var run = world.run("WITH MEMBER [Measures].[N] AS 'Count(NonEmpty(" + COUNTRIES + ", " + PRODUCTS + "))'"
                    + " MEMBER [Measures].[NC] AS 'Count(NonEmptyCrossJoin(" + COUNTRIES + ", " + PRODUCTS + "))'"
                    + " SELECT {[Measures].[N], [Measures].[NC]} ON 0, {[Year].[Year].[All Year],"
                    + " [Year].[Year].[2023], [Year].[Year].[2024]} ON 1 FROM [Sales]");
            assertThatMdx(run).cell(on("Year", "All Year"), on("Measures", "N")).hasNumber(2);
            assertThatMdx(run).cell(on("Year", "2023"), on("Measures", "N")).hasNumber(1);
            assertThatMdx(run).cell(on("Year", "2024"), on("Measures", "N")).hasNumber(1);
            assertThatMdx(run).cell(on("Year", "All Year"), on("Measures", "NC")).hasNumber(2);
            assertThatMdx(run).cell(on("Year", "2023"), on("Measures", "NC")).hasNumber(1);
        }
    }

    @Test
    void generateOverNonEmptyCrossJoinGivesEachMemberWithDataOnce() {
        try (World world = world()) {
            assertThat(rows(world, "Generate(NonEmptyCrossJoin(" + COUNTRIES + ", " + PRODUCTS + "),"
                    + " {[Geo].[Geo].CurrentMember})", "")).containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]");
        }
    }
}
