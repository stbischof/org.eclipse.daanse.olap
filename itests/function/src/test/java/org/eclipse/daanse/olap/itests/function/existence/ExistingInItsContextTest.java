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
package org.eclipse.daanse.olap.itests.function.existence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * EXISTING keeps the elements of a set that lie on one line of ancestors with the context: the row, a slicer of
 * one or of several members, the member Generate sets.
 *
 * <pre>
 * DE (Berlin 1, Jena 2), FR (Paris 4)
 * </pre>
 */
class ExistingInItsContextTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 1).add()
                        .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 2).add()
                        .fact("Sales").at("Geo", "FR", "Paris").value("Amount", 4).add());
    }

    private static final String CITIES = "[Geo].[Geo].[City].Members";

    @Test
    void theRowMemberKeepsItsDescendantsAndDropsTheOthers() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[N] AS 'Count(EXISTING " + CITIES + ")'"
                    + " SELECT {[Measures].[N]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]");
            assertThatMdx(run).cell(on("Geo", "DE"), on("Measures", "N")).hasNumber(2);
            assertThatMdx(run).cell(on("Geo", "FR"), on("Measures", "N")).hasNumber(1);
        }
    }

    @Test
    void ancestorsStaySiblingsGo() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[N] AS 'Count(EXISTING [Geo].[Geo].Members)'"
                    + " SELECT {[Measures].[N]} ON 0, {[Geo].[Geo].[DE].[Berlin]} ON 1 FROM [Sales]");
            // All Geo, DE and Berlin; not Jena, FR or Paris
            assertThatMdx(run).cell(on("Geo", "Berlin"), on("Measures", "N")).hasNumber(3);
        }
    }

    @Test
    void aSlicerOfSeveralMembersKeepsWhatLiesUnderAnyOfThem() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[N] AS 'Count(EXISTING " + CITIES + ")'"
                    + " SELECT {[Measures].[N]} ON 0 FROM [Sales]"
                    + " WHERE {[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[FR].[Paris]}");
            assertThatMdx(run).cell(on("Measures", "N")).hasNumber(2);
        }
    }

    @Test
    void generateSetsTheContextEachElementOnce() {
        try (World world = world()) {
            var outcome = world.run("SELECT {[Measures].[Amount]} ON 0, Generate([Geo].[Geo].[Country].Members,"
                    + " EXISTING " + CITIES + ") ON 1 FROM [Sales]");
            List<String> rows = outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure()))
                    .axis(1).orElseThrow().uniqueNames();
            assertThat(rows).containsExactly("[Geo].[Geo].[DE].[Berlin]", "[Geo].[Geo].[DE].[Jena]",
                    "[Geo].[Geo].[FR].[Paris]");
        }
    }

    @Test
    void aggregateOverExistingWithoutAMatchIsEmpty() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[X] AS"
                    + " 'Aggregate(EXISTING {[Geo].[Geo].[FR].[Paris]}, [Measures].[Amount])'"
                    + " SELECT {[Measures].[X]} ON 0, {[Geo].[Geo].[DE], [Geo].[Geo].[FR]} ON 1 FROM [Sales]");
            assertThatMdx(run).cell(on("Geo", "DE"), on("Measures", "X")).isEmpty();
            assertThatMdx(run).cell(on("Geo", "FR"), on("Measures", "X")).hasNumber(4);
        }
    }

    /** Over a set of tuples only the restricted hierarchy narrows: the years stay whole under each country. */
    @Test
    void overTuplesOnlyTheRestrictedHierarchyNarrows() {
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE", "Berlin").at("Year", "2023").value("Amount", 1).add()
                        .fact("Sales").at("Geo", "DE", "Jena").at("Year", "2024").value("Amount", 2).add()
                        .fact("Sales").at("Geo", "FR", "Paris").at("Year", "2023").value("Amount", 4).add())) {
            var run = world.run("WITH MEMBER [Measures].[N] AS 'Count(EXISTING CrossJoin(" + CITIES
                    + ", [Year].[Year].[Year].Members))' SELECT {[Measures].[N]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]");
            assertThatMdx(run).cell(on("Geo", "DE"), on("Measures", "N")).hasNumber(4);
            assertThatMdx(run).cell(on("Geo", "FR"), on("Measures", "N")).hasNumber(2);
        }
    }
}
