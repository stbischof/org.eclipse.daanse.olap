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
package org.eclipse.daanse.olap.itests.function.existence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * What AddCalculatedMembers, StripCalculatedMembers and .AllMembers do with calculated members of a query.
 *
 * <pre>
 * Geo (All Geo) > Country > City:  DE (Berlin, Jena), FR (Paris);  WITH MEMBER [DE].[Extra], [FR].[More]
 * </pre>
 */
class CalculatedMembersInASetTest {

    private static final String WITH = "WITH MEMBER [Geo].[Geo].[DE].[Extra] AS '1' MEMBER [Geo].[Geo].[FR].[More] AS '2' ";

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 1).add()
                        .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 2).add()
                        .fact("Sales").at("Geo", "FR", "Paris").value("Amount", 3).add());
    }

    private static List<String> rows(World world, String set) {
        var outcome = world.run(WITH + "SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]");
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure())).axis(1).orElseThrow()
                .uniqueNames().stream().map(name -> name.substring(name.lastIndexOf('[') + 1, name.length() - 1)).toList();
    }

    @Test
    void addCalculatedMembersAppendsTheCalculatedOnesOfTheSameParentOnce() {
        try (World world = world()) {
            assertThat(rows(world, "AddCalculatedMembers({[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[DE].[Jena]})"))
                    .containsExactly("Berlin", "Jena", "Extra");
            assertThat(rows(world, "AddCalculatedMembers({[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[DE].[Extra]})"))
                    .as("no member twice").containsExactly("Berlin", "Extra");
        }
    }

    @Test
    void stripCalculatedMembersRemovesExactlyTheCalculatedOnes() {
        try (World world = world()) {
            assertThat(rows(world, "StripCalculatedMembers({[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[DE].[Extra], "
                    + "[Geo].[Geo].[DE].[Jena]})")).containsExactly("Berlin", "Jena");
        }
    }

    @Test
    void allMembersAddsTheCalculatedOnesAndMembersLeavesThemOut() {
        try (World world = world()) {
            assertThat(rows(world, "[Geo].[Geo].[City].Members")).containsExactly("Berlin", "Jena", "Paris");
            assertThat(rows(world, "[Geo].[Geo].[City].AllMembers")).contains("Berlin", "Jena", "Paris", "Extra", "More")
                    .hasSize(5);
        }
    }

    @Test
    void aSetOfTuplesIsRefusedWithAMessage() {
        try (World world = world()) {
            var outcome = world.run(WITH + "SELECT {[Measures].[Amount]} ON 0, AddCalculatedMembers("
                    + "CrossJoin({[Geo].[Geo].[DE]}, {[Measures].[Amount]})) ON 1 FROM [Sales]");
            assertThat(outcome.succeeded()).as(outcome.toString()).isFalse();
            assertThat(outcome.describeFailure()).doesNotContain("Failed to parse").containsIgnoringCase("AddCalculatedMembers");
        }
    }
}
