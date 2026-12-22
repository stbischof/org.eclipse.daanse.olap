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

import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Exists(A, B) keeps each tuple of A whose members lie on one line of ancestors with a member of B in every
 * hierarchy both share - matched by hierarchy, not by place; only the structure counts, not the data.
 *
 * <pre>
 * Geo: DE (Berlin, Jena), FR (Paris), IT without facts;  Year: 2023, 2024
 * </pre>
 */
class ExistsByHierarchyTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount")).build(), store -> {
                    store.fact("Sales").at("Geo", "DE", "Berlin").at("Year", "2023").value("Amount", 1).add()
                            .fact("Sales").at("Geo", "DE", "Jena").at("Year", "2024").value("Amount", 2).add()
                            .fact("Sales").at("Geo", "FR", "Paris").at("Year", "2023").value("Amount", 4).add();
                    store.members("Geo").addPath(MemberSpec.of("IT"));
                });
    }

    private static String names(World world, String set) {
        var outcome = world.run("SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]");
        List<String> names = outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure())).axis(1)
                .orElseThrow().uniqueNames();
        return String.join(" ", names.stream().flatMap(n -> Arrays.stream(n.split(" / ")))
                .map(n -> n.substring(n.lastIndexOf('[') + 1, n.length() - 1)).toList());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', nullValues = "-", value = {
            // a member of B and its descendants and ancestors in A
            "Exists([Geo].[Geo].[City].Members, {[Geo].[Geo].[DE]})                        ; Berlin Jena",
            "Exists([Geo].[Geo].[Country].Members, {[Geo].[Geo].[DE].[Jena]})              ; DE",
            // several members and levels in B
            "Exists([Geo].[Geo].[City].Members, {[Geo].[Geo].[FR], [Geo].[Geo].[DE].[Berlin]}) ; Berlin Paris",
            // matched by hierarchy, not by place: B's tuple has Year first
            "Exists(CrossJoin([Geo].[Geo].[Country].Members, [Year].[Year].[Year].Members), {([Year].[Year].[2024], [Geo].[Geo].[DE])}) ; DE 2024",
            // a hierarchy on one side only restricts nothing
            "Exists([Geo].[Geo].[Country].Members, {[Year].[Year].[2023]})                ; DE FR IT",
            // structure, not data: All of B gives A whole, IT without facts included
            "Exists([Geo].[Geo].[Country].Members, {[Geo].[Geo].[All Geo]})               ; DE FR IT",
            // repetitions of A stay in order
            "Exists({[Geo].[Geo].[FR], [Geo].[Geo].[DE], [Geo].[Geo].[FR]}, {[Geo].[Geo].[All Geo]}) ; FR DE FR",
            // an empty A gives an empty set
            "Exists(Filter([Geo].[Geo].[Country].Members, 1 = 0), {[Geo].[Geo].[DE]})     ; -" })
    void exactlyTheTuplesOnALineOfAncestorsWithBStay(String call, String expected) {
        try (World world = world()) {
            assertThat(names(world, call.trim())).isEqualTo(expected == null ? "" : expected.trim());
        }
    }

    /** A hierarchy on one side only restricts nothing, also when its default member is no All member. */
    @Test
    void aHierarchyOnOneSideWhoseDefaultIsNoAllMemberRestrictsNothing() {
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.noAllMember().level("Year")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 1).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2024").value("Amount", 2).add())) {
            assertThat(names(world, "Exists([Geo].[Geo].[Country].Members, {[Year].[Year].[2024]})")).isEqualTo("DE FR");
            assertThat(names(world, "Exists([Year].[Year].[Year].Members, {[Geo].[Geo].[DE]})")).isEqualTo("2023 2024");
        }
    }
}
