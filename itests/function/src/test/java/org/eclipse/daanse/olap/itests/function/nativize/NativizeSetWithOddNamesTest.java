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
package org.eclipse.daanse.olap.itests.function.nativize;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * NativizeSet over levels whose dimension, hierarchy and level names carry an underscore, a dot or a bracket
 * gives the tuples the plain set gives, below the threshold and above it, where the levels are replaced by
 * placeholders and turned back.
 */
class NativizeSetWithOddNamesTest {

    private static World world(int threshold) {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Item_Kind", d -> d.hierarchy("Kind.Tree", h -> h.allMember("All").level("Lvl(1)")))
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").atHierarchy("Item_Kind", "Kind.Tree", "a_b").at("Geo", "DE").value("Amount", 1).add()
                        .fact("Sales").atHierarchy("Item_Kind", "Kind.Tree", "c.d").at("Geo", "FR").value("Amount", 2).add())
                .config("nativizeMinThreshold", threshold);
    }

    private static final String SET = "CrossJoin([Item_Kind].[Kind.Tree].[Lvl(1)].Members, [Geo].[Geo].[Country].Members)";

    private static List<String> rows(World world, String set) {
        var outcome = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY " + set + " ON 1 FROM [Sales]");
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure())).axis(1).orElseThrow()
                .uniqueNames();
    }

    @ParameterizedTest(name = "threshold {0}")
    @ValueSource(ints = { 0, 1_000_000 })
    void theNativizedSetGivesTheTuplesOfThePlainOne(int threshold) {
        try (World world = world(threshold)) {
            List<String> plain = rows(world, SET);
            assertThat(plain).containsExactly("[Item_Kind].[Kind.Tree].[a_b] / [Geo].[Geo].[DE]",
                    "[Item_Kind].[Kind.Tree].[c.d] / [Geo].[Geo].[FR]");
            assertThat(rows(world, "NativizeSet(" + SET + ")")).isEqualTo(plain);
            // two hierarchies: the levels go into the substitution map and the set takes the native path
            assertThat(world.compile("NativizeSet(" + SET + ")").calc().getClass().getSimpleName())
                    .isEqualTo("NativeListCalc");
        }
    }

    /**
     * A level reached by Levels(n) is no level expression: the rewriting leaves it as it is and reads the plain level
     * natively; the tuples are those of the plain set (a ClassCastException before).
     */
    @ParameterizedTest(name = "threshold {0}")
    @ValueSource(ints = { 0, 1_000_000 })
    void aLevelByItsNumberIsLeftAsItIs(int threshold) {
        String byNumber = "CrossJoin([Item_Kind].[Kind.Tree].Levels(1).Members, [Geo].[Geo].[Country].Members)";
        try (World world = world(threshold)) {
            assertThat(rows(world, "NativizeSet(" + byNumber + ")")).isEqualTo(rows(world, byNumber))
                    .containsExactly("[Item_Kind].[Kind.Tree].[a_b] / [Geo].[Geo].[DE]",
                            "[Item_Kind].[Kind.Tree].[c.d] / [Geo].[Geo].[FR]");
        }
    }
}
