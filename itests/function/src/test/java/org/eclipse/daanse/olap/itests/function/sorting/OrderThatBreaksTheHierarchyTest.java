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
package org.eclipse.daanse.olap.itests.function.sorting;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.AxisAssert;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Order with a broken hierarchy ranks members and tuples flat by their value, whatever branch they hang from.
 *
 * <pre>
 * Region        Amount  Signal        per channel        Shop   Post
 * All Region      100                 Ahead                30     10
 * ├─ North         50                 Behind                4      6
 * │  ├─ Ahead      40    +Infinity    Calm                 25      5
 * │  ├─ Behind     10    NaN          Deep                  8     12
 * │  └─ Idle        .      .
 * └─ South         50
 *    ├─ Calm       30    -Infinity
 *    ├─ Deep       20    7
 *    └─ Still       .      .
 * </pre>
 */
class OrderThatBreaksTheHierarchyTest {

    private static final String AHEAD = "[Region].[Region].[North].[Ahead]";
    private static final String BEHIND = "[Region].[Region].[North].[Behind]";
    private static final String IDLE = "[Region].[Region].[North].[Idle]";
    private static final String CALM = "[Region].[Region].[South].[Calm]";
    private static final String DEEP = "[Region].[Region].[South].[Deep]";
    private static final String STILL = "[Region].[Region].[South].[Still]";
    private static final String SHOP = "[Channel].[Channel].[Shop]";
    private static final String POST = "[Channel].[Channel].[Post]";

    private static final String AMOUNT = "[Measures].[Amount]";
    private static final String ALL_SIX = "{" + AHEAD + ", " + BEHIND + ", " + IDLE + ", " + CALM + ", " + DEEP
            + ", " + STILL + "}";
    private static final String THE_FOUR_WITH_FACTS = "{" + AHEAD + ", " + BEHIND + ", " + CALM + ", " + DEEP + "}";

    static final World MARKET = World.of(Olap.catalog("Market")
            .cube("Sales", c -> c
                    .dimension("Region", d -> d.hierarchy(h -> h.level("Area").level("Spot")))
                    .dimension("Channel", d -> d.hierarchy(h -> h.level("Way")))
                    .measure("Amount")
                    .measure("Signal")
                    .calculatedMember("Negated", AMOUNT + " * -1")
                    .calculatedMember("Share", AMOUNT + " / (" + AMOUNT + ", [Region].[Region].[All Region])")
                    .calculatedMember("Both", SHOP + " + " + POST, m -> m.hierarchy("[Channel].[Channel]"))).build(),
            store -> {
                store.members("Region").add("North", "Idle").add("South", "Still");
                store.fact("Sales").at("Region", "North", "Ahead").at("Channel", "Shop").value("Amount", 30)
                        .value("Signal", Double.POSITIVE_INFINITY).add();
                store.fact("Sales").at("Region", "North", "Ahead").at("Channel", "Post").value("Amount", 10).add();
                store.fact("Sales").at("Region", "North", "Behind").at("Channel", "Shop").value("Amount", 4)
                        .value("Signal", Double.NaN).add();
                store.fact("Sales").at("Region", "North", "Behind").at("Channel", "Post").value("Amount", 6).add();
                store.fact("Sales").at("Region", "South", "Calm").at("Channel", "Shop").value("Amount", 25)
                        .value("Signal", Double.NEGATIVE_INFINITY).add();
                store.fact("Sales").at("Region", "South", "Calm").at("Channel", "Post").value("Amount", 5).add();
                store.fact("Sales").at("Region", "South", "Deep").at("Channel", "Shop").value("Amount", 8)
                        .value("Signal", 7).add();
                store.fact("Sales").at("Region", "South", "Deep").at("Channel", "Post").value("Amount", 12).add();
            });

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(MARKET);

    @Nested
    class WhenMembersOfTwoBranchesAreRankedByAStoredMeasure {

        @Test
        void theLargestValueLeadsAndTheEmptyOnesCloseInTheirInputOrder() {
            ordered("Order(" + ALL_SIX + ", " + AMOUNT + ", BDESC)")
                    .hasUniqueNames(AHEAD, CALM, DEEP, BEHIND, IDLE, STILL);
        }

        @Test
        void theEmptyOnesOpenTheAscendingOrderInTheirInputOrder() {
            ordered("Order(" + ALL_SIX + ", " + AMOUNT + ", BASC)")
                    .hasUniqueNames(IDLE, STILL, BEHIND, DEEP, CALM, AHEAD);
        }
    }

    @Nested
    class WhenTheKeyIsACalculatedMeasure {

        @Test
        void aNegatedValueTurnsTheRankingAround() {
            ordered("Order(" + THE_FOUR_WITH_FACTS + ", [Measures].[Negated], BDESC)")
                    .hasUniqueNames(BEHIND, DEEP, CALM, AHEAD);
        }

        @Test
        void aShareOfTheWholeRanksLikeTheValueItIsTakenFrom() {
            ordered("Order(" + THE_FOUR_WITH_FACTS + ", [Measures].[Share], BDESC)")
                    .hasUniqueNames(AHEAD, CALM, DEEP, BEHIND);
        }

        /** A share of nothing is empty: Idle and Still close BDESC and open BASC, in their input order. */
        @Test
        void membersWithoutFactsHaveAnEmptyShareAndStandAtTheEmptyEnd() {
            ordered("Order(" + ALL_SIX + ", [Measures].[Share], BDESC)")
                    .hasUniqueNames(AHEAD, CALM, DEEP, BEHIND, IDLE, STILL);
            ordered("Order(" + ALL_SIX + ", [Measures].[Share], BASC)")
                    .hasUniqueNames(IDLE, STILL, BEHIND, DEEP, CALM, AHEAD);
        }

        @Test
        void aRowSumOverACalculatedSumMemberRanksTheSameWay() {
            ordered("Order(" + THE_FOUR_WITH_FACTS + ", ([Channel].[Channel].[Both], " + AMOUNT + "), BDESC)")
                    .hasUniqueNames(AHEAD, CALM, DEEP, BEHIND);
        }
    }

    @Nested
    class WhenTheElementsArePairsOfTwoHierarchies {

        private static final String PAIRS = "CrossJoin({" + AHEAD + ", " + BEHIND + "}, {" + SHOP + ", " + POST
                + "})";

        @Test
        void thePairsAreRankedFlatWithoutRegardToTheirFirstMember() {
            ordered("Order(" + PAIRS + ", " + AMOUNT + ", BDESC)").hasUniqueNames(AHEAD + " / " + SHOP,
                    AHEAD + " / " + POST, BEHIND + " / " + POST, BEHIND + " / " + SHOP);
        }

        @Test
        void theAscendingOrderIsTheSameListReadBackwards() {
            ordered("Order(" + PAIRS + ", " + AMOUNT + ", BASC)").hasUniqueNames(BEHIND + " / " + SHOP,
                    BEHIND + " / " + POST, AHEAD + " / " + POST, AHEAD + " / " + SHOP);
        }
    }

    @Nested
    class WhenTheValuesReachBeyondTheOrdinaryNumbers {

        private static final String FIVE = "{" + AHEAD + ", " + BEHIND + ", " + DEEP + ", " + CALM + ", " + STILL
                + "}";

        @Test
        void aboveEverythingComesFirstThenNoNumberThenTheFiniteOnesThenBelowEverythingThenTheEmptyCell() {
            ordered("Order(" + FIVE + ", [Measures].[Signal], BDESC)")
                    .hasUniqueNames(AHEAD, BEHIND, DEEP, CALM, STILL);
        }
    }

    private static AxisAssert ordered(String setExpression) {
        return assertThatMdx(olap.world().run("SELECT {" + AMOUNT + "} ON COLUMNS, " + setExpression
                + " ON ROWS FROM [Sales]")).succeeded().rows();
    }
}
