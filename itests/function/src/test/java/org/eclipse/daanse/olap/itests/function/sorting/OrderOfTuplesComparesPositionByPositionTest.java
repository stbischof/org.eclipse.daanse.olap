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
 * Order without a broken hierarchy compares tuples position by position, each position in the context of the
 * ones before it.
 *
 * <pre>
 * Region        Amount      Channel        Amount     per channel   Web   Shop
 * All Region      40        All Channel      40       Ahead          15     10
 * ├─ North        30        ├─ Online        20       Behind          2      3
 * │  ├─ Ahead     25        │  └─ Web        20       Deep            3      7
 * │  └─ Behind     5        └─ Offline       20
 * └─ South        10           └─ Shop       20
 *    └─ Deep      10
 * </pre>
 */
class OrderOfTuplesComparesPositionByPositionTest {

    private static final String NORTH = "[Region].[Region].[North]";
    private static final String AHEAD = "[Region].[Region].[North].[Ahead]";
    private static final String BEHIND = "[Region].[Region].[North].[Behind]";
    private static final String DEEP = "[Region].[Region].[South].[Deep]";
    private static final String ALL_REGION = "[Region].[Region].[All Region]";
    private static final String ONLINE = "[Channel].[Channel].[Online]";
    private static final String OFFLINE = "[Channel].[Channel].[Offline]";
    private static final String WEB = "[Channel].[Channel].[Online].[Web]";
    private static final String SHOP = "[Channel].[Channel].[Offline].[Shop]";

    private static final String AMOUNT = "[Measures].[Amount]";
    private static final String THREE_SPOTS = "{" + AHEAD + ", " + BEHIND + ", " + DEEP + "}";

    static final World TRADE = World.of(Olap.catalog("Trade")
            .cube("Sales", c -> c
                    .dimension("Region", d -> d.hierarchy(h -> h.level("Area").level("Spot")))
                    .dimension("Channel", d -> d.hierarchy(h -> h.level("Kind").level("Way")))
                    .measure("Amount")).build(),
            store -> store
                    .fact("Sales").at("Region", "North", "Ahead").at("Channel", "Online", "Web")
                    .value("Amount", 15).add()
                    .fact("Sales").at("Region", "North", "Ahead").at("Channel", "Offline", "Shop")
                    .value("Amount", 10).add()
                    .fact("Sales").at("Region", "North", "Behind").at("Channel", "Online", "Web")
                    .value("Amount", 2).add()
                    .fact("Sales").at("Region", "North", "Behind").at("Channel", "Offline", "Shop")
                    .value("Amount", 3).add()
                    .fact("Sales").at("Region", "South", "Deep").at("Channel", "Online", "Web")
                    .value("Amount", 3).add()
                    .fact("Sales").at("Region", "South", "Deep").at("Channel", "Offline", "Shop")
                    .value("Amount", 7).add());

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(TRADE);

    @Nested
    class WhenTheTuplesSpanTwoHierarchies {

        private static final String PAIRS = "CrossJoin(" + THREE_SPOTS + ", {" + WEB + ", " + SHOP + "})";

        @Test
        void theFirstPositionDecidesAndTheSecondOnlyWithinTheSameFirstMember() {
            ordered("Order(" + PAIRS + ", " + AMOUNT + ")").hasUniqueNames(DEEP + " / " + WEB, DEEP + " / " + SHOP,
                    BEHIND + " / " + WEB, BEHIND + " / " + SHOP, AHEAD + " / " + SHOP, AHEAD + " / " + WEB);
        }
    }

    @Nested
    class WhenAParentAndItsChildrenShareAnAxis {

        private static final String DRILLED = "CrossJoin(ToggleDrillState({" + NORTH + "}, {" + NORTH + "}), {"
                + WEB + "})";

        @Test
        void theParentStaysAboveItsChildrenAndTheChildrenFollowTheirValue() {
            ordered("Order(" + DRILLED + ", " + AMOUNT + ")").hasUniqueNames(NORTH + " / " + WEB,
                    BEHIND + " / " + WEB, AHEAD + " / " + WEB);
        }
    }

    @Nested
    class WhenTwoSiblingsAreWorthTheSame {

        @Test
        void aSetOfMembersKeepsThemInTheirOrderEvenDescending() {
            ordered("Order({" + ONLINE + ", " + OFFLINE + "}, " + AMOUNT + ", DESC)")
                    .hasUniqueNames(ONLINE, OFFLINE);
        }

        @Test
        // a tie keeps the natural order also among tuples, as in Mondrian 4 and in SSAS
        void aSetOfTuplesKeepsThemInTheirOrderAsWell() {
            ordered("Order(CrossJoin({" + ALL_REGION + "}, {" + ONLINE + ", " + OFFLINE + "}), " + AMOUNT
                    + ", DESC)").hasUniqueNames(ALL_REGION + " / " + ONLINE, ALL_REGION + " / " + OFFLINE);
        }
    }

    /**
     * The key leaves a position out: without a break the tuples still stand in the order of their hierarchies, as
     * SSAS orders them (a constant key over Category x Gender). The
     * comparison read only the positions the key depends on, so a constant key left the set as written.
     */
    @Nested
    class WhenTheKeyLeavesAPositionOut {

        @Test
        void aConstantKeyStillOrdersByTheHierarchies() {
            ordered("Order(CrossJoin({" + DEEP + ", " + AHEAD + "}, {" + SHOP + ", " + WEB + "}), 1, DESC)")
                    .hasUniqueNames(AHEAD + " / " + WEB, AHEAD + " / " + SHOP, DEEP + " / " + WEB,
                            DEEP + " / " + SHOP);
        }

        @Test
        void aKeyOfTheSecondPositionStillOrdersTheFirst() {
            ordered("Order(CrossJoin({" + DEEP + ", " + AHEAD + "}, {" + WEB + "}), [Channel].[Channel].CurrentMember"
                    + ".Name, DESC)").hasUniqueNames(AHEAD + " / " + WEB, DEEP + " / " + WEB);
        }
    }

    private static AxisAssert ordered(String setExpression) {
        return assertThatMdx(olap.world().run("SELECT {" + AMOUNT + "} ON COLUMNS, " + setExpression
                + " ON ROWS FROM [Sales]")).succeeded().rows();
    }
}
