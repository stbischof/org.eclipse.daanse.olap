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
package org.eclipse.daanse.olap.itests.function.descendants;

import static org.eclipse.daanse.olap.testkit.world.SetAssert.thatSet;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * With LEAVES the answer holds the members without children between the member and the given distance, and the
 * members at that distance (SSAS).
 *
 * <pre>
 * Geo (no All member)   Amount    Mixed             Staff (members nest)
 * DE                      100     All Mixed         All Staff
 * ├─ North                 30     ├─ X              └─ A
 * │  ├─ NORTH_1                 10     │  └─ X1             ├─ B            distance 1, no children
 * │  └─ NORTH_2                 20     └─ Y                 ├─ C
 * └─ South                 70        (no item)         │  └─ C1        distance 2, no children
 *    ├─ SOUTH_1                 30                          └─ D
 *    └─ SOUTH_2                 40                             └─ D1
 *                                                            └─ D2     distance 3, no children
 * </pre>
 */
class DescendantsOfTheMembersWithoutChildrenTest {

    private static final String DE = "[Geo].[Geo].[DE]";
    private static final String NORTH = "[Geo].[Geo].[DE].[North]";
    private static final String NORTH_1 = "[Geo].[Geo].[DE].[North].[N1]";
    private static final String NORTH_2 = "[Geo].[Geo].[DE].[North].[N2]";
    private static final String SOUTH_1 = "[Geo].[Geo].[DE].[South].[S1]";
    private static final String SOUTH_2 = "[Geo].[Geo].[DE].[South].[S2]";
    private static final String A = "[Staff].[Staff].[A]";
    private static final String B = "[Staff].[Staff].[A].[B]";
    private static final String C1 = "[Staff].[Staff].[A].[C].[C1]";
    private static final String D2 = "[Staff].[Staff].[A].[D].[D1].[D2]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.noAllMember()
                            .level("Country").level("Region").level("City")))
                    .dimension("Mixed", d -> d.hierarchy(h -> h.level("Group").level("Item")))
                    .dimension("Staff", d -> d.hierarchy(h -> h.parentChild().level("Staff")))
                    .measure("Amount"))
            .build(), store -> {
                store.fact("Sales").at("Geo", "DE", "North", "N1").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "DE", "North", "N2").value("Amount", 20).add()
                        .fact("Sales").at("Geo", "DE", "South", "S1").value("Amount", 30).add()
                        .fact("Sales").at("Geo", "DE", "South", "S2").value("Amount", 40).add();
                store.members("Mixed").add("X", "X1").add("Y");
                store.members("Staff").add("A", "B").add("A", "C", "C1").add("A", "D", "D1", "D2");
            }));

    @Nested
    class WhenNoDistanceIsGiven {

        @Test
        void everyMemberWithoutChildrenUnderTheOneAskedComesBack(World world) {
            thatSet(world, "Descendants(" + DE + ", , LEAVES)").is(NORTH_1, NORTH_2, SOUTH_1, SOUTH_2);
        }

        /** A leaf is its own result without a distance too (Analysis Services counts 1). */
        @Test
        void aMemberWithoutChildrenIsItsOwnLeaf(World world) {
            thatSet(world, "Descendants(" + NORTH_1 + ", , LEAVES)").is(NORTH_1);
        }
    }

    /**
     * A distance of d holds the edge of the tree down to d: the members d steps below, whether leaves or not,
     * and the leaves above them, as Analysis Services answers it. Mondrian ran one round further and kept
     * only leaves: d + 1 steps, nothing that has children. A member without children brings itself along,
     * with a distance or without one.
     */
    @Nested
    class WhenTheDistanceIsGiven {

        @Test
        void aDistanceOfNoneKeepsOnlyTheMemberItselfAndOnlyIfItHasNoChildren(World world) {
            thatSet(world, "Descendants(" + NORTH_1 + ", 0, LEAVES)").is(NORTH_1);
        }

        @Test
        void aDistanceOfNoneHoldsTheMemberItselfAlsoWithChildren(World world) {
            // Mondrian: empty
            thatSet(world, "Descendants(" + DE + ", 0, LEAVES)").is(DE);
        }

        @Test
        void aDistanceOfOneHoldsTheMembersOneStepDown(World world) {
            // Mondrian: the leaves two steps down, NORTH_1, NORTH_2, SOUTH_1, SOUTH_2
            thatSet(world, "Descendants(" + DE + ", 1, LEAVES)").is(NORTH, "[Geo].[Geo].[DE].[South]");
        }

        @Test
        void aDistanceThatReachesTheLeavesHoldsThem(World world) {
            thatSet(world, "Descendants(" + DE + ", 2, LEAVES)").is(NORTH_1, NORTH_2, SOUTH_1, SOUTH_2);
        }

        @Test
        void aNegativeDistanceHoldsEveryLeafUnderTheMember(World world) {
            thatSet(world, "Descendants(" + DE + ", -1, LEAVES)").is(NORTH_1, NORTH_2, SOUTH_1, SOUTH_2);
        }

        @Test
        void aVeryLargeDistanceHoldsEveryLeafAsWell(World world) {
            thatSet(world, "Descendants(" + DE + ", 1000, LEAVES)").is(NORTH_1, NORTH_2, SOUTH_1, SOUTH_2);
        }
    }

    @Nested
    class WhenALevelMarksTheCut {

        @Test
        void aMemberOnThatLevelWithoutChildrenCountsAsALeaf(World world) {
            thatSet(world, "Descendants([Mixed].[Mixed].[All Mixed], [Mixed].[Mixed].[Item], LEAVES)")
                    .is("[Mixed].[Mixed].[X].[X1]", "[Mixed].[Mixed].[Y]");
        }

        @Test
        void aMemberOnThatLevelCountsAsALeafEvenWithChildrenBelowIt(World world) {
            thatSet(world, "Descendants(" + DE + ", [Geo].[Geo].[Region], LEAVES)").is(NORTH,
                    "[Geo].[Geo].[DE].[South]");
        }
    }

    @Nested
    class WhenTheMembersNestWithinOneLevel {

        @Test
        void aDistanceOfTwoHoldsTheLeavesAboveAndTheMembersTwoStepsDown(World world) {
            // Mondrian: the leaf three steps down as well, B, C1, D2
            thatSet(world, "Descendants(" + A + ", 2, LEAVES)").is(B, C1, "[Staff].[Staff].[A].[D].[D1]");
        }

        @Test
        void aDistanceThatCoversTheDeepestBranchHoldsEveryLeaf(World world) {
            thatSet(world, "Descendants(" + A + ", 3, LEAVES)").is(B, C1, D2);
        }

        @Test
        void askingTwiceGivesTheSameAnswer(World world) {
            thatSet(world, "Descendants(" + A + ", 3, LEAVES)").is(B, C1, D2);
            thatSet(world, "Descendants(" + A + ", 3, LEAVES)").is(B, C1, D2);
        }
    }

    @Nested
    class WhenALeafSitsAboveTheDeepestLevel {

        @Test
        void itIsFoundWithoutADistanceAsWell(World world) {
            thatSet(world, "Descendants([Mixed].[Mixed].[All Mixed], , LEAVES)")
                    .is("[Mixed].[Mixed].[X].[X1]", "[Mixed].[Mixed].[Y]");
        }
    }

    @Nested
    class WhenTheWholeHierarchyWithoutAnAllMemberIsAsked {

        @Test
        void theRegionsAreNotLeavesButTheCitiesAre(World world) {
            thatSet(world, "Descendants(" + NORTH + ", , LEAVES)").is(NORTH_1, NORTH_2);
        }
    }
}
