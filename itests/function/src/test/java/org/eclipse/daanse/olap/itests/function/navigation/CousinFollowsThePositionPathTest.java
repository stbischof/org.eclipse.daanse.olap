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
package org.eclipse.daanse.olap.itests.function.navigation;

import static org.eclipse.daanse.olap.testkit.world.SetAssert.thatSet;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Cousin walks down the second member taking the same position under each parent as the path of the first
 * member does.
 *
 * <pre>
 * Geo                       Amount
 * All Geo                     190
 * ├─ DE                       100
 * │  ├─ North                  70
 * │  │  ├─ Jena                30    (J1 10, J2 20)
 * │  │  └─ Erfurt              40    (E1 15, E2 25)
 * │  └─ South                  30
 * │     └─ Munich              30    (M1 30)
 * └─ FR                        90
 *    ├─ Nord                   80
 *    │  ├─ Lille               35    (L1 15, L2 20)
 *    │  └─ Rouen               45    (R1 20, R2 25)
 *    └─ Sud                    10
 *       └─ Nice                10    (C1 10)
 * </pre>
 */
class CousinFollowsThePositionPathTest {

    private static final String DE = "[Geo].[Geo].[DE]";
    private static final String FR = "[Geo].[Geo].[FR]";
    private static final String NORTH = "[Geo].[Geo].[DE].[North]";
    private static final String ERFURT = "[Geo].[Geo].[DE].[North].[Erfurt]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("Region").level("City")
                            .level("Shop")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "DE", "North", "Jena", "J1").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "DE", "North", "Jena", "J2").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "DE", "North", "Erfurt", "E1").value("Amount", 15).add()
                    .fact("Sales").at("Geo", "DE", "North", "Erfurt", "E2").value("Amount", 25).add()
                    .fact("Sales").at("Geo", "DE", "South", "Munich", "M1").value("Amount", 30).add()
                    .fact("Sales").at("Geo", "FR", "Nord", "Lille", "L1").value("Amount", 15).add()
                    .fact("Sales").at("Geo", "FR", "Nord", "Lille", "L2").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "FR", "Nord", "Rouen", "R1").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "FR", "Nord", "Rouen", "R2").value("Amount", 25).add()
                    .fact("Sales").at("Geo", "FR", "Sud", "Nice", "C1").value("Amount", 10).add()));

    @Nested
    class WhenTheMemberSitsOneLevelBelowTheOtherOne {

        @Test
        void theCousinIsTheChildAtTheSamePosition(World world) {
            thatSet(world, "{Cousin(" + NORTH + ", " + FR + ")}").is("[Geo].[Geo].[FR].[Nord]");
        }
    }

    @Nested
    class WhenTheMemberSitsTwoOrThreeLevelsBelowTheOtherOne {

        @Test
        void twoLevelsFollowTwoPositions(World world) {
            thatSet(world, "{Cousin(" + ERFURT + ", " + FR + ")}").is("[Geo].[Geo].[FR].[Nord].[Rouen]");
        }

        @Test
        void threeLevelsFollowThreePositions(World world) {
            thatSet(world, "{Cousin(" + ERFURT + ".[E2], " + FR + ")}")
                    .is("[Geo].[Geo].[FR].[Nord].[Rouen].[R2]");
        }
    }

    @Nested
    class WhenTheBranchesHaveDifferentNumbersOfChildren {

        @Test
        void onlyThePositionsCountNotTheNames(World world) {
            thatSet(world, "{Cousin(" + DE + ".[South].[Munich], " + FR + ")}")
                    .is("[Geo].[Geo].[FR].[Sud].[Nice]");
        }
    }

    @Nested
    class WhenBothMembersAreOnTheSameLevel {

        @Test
        void theCousinIsTheSecondMemberItself(World world) {
            thatSet(world, "{Cousin(" + DE + ", " + FR + ")}").is(FR);
        }
    }

    @Nested
    class WhenAStepOfThePathHasTooFewChildren {

        @Test
        void thereIsNoCousinButTheNullMember(World world) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[Who] AS 'Cousin(" + ERFURT + ", " + FR
                    + ".[Sud]).Name' SELECT {[Measures].[Who]} ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Who")).isEmpty();
        }
    }

    @Nested
    class WhenTheMemberSitsAboveTheOtherOne {

        @Test
        void thereIsNoCousinEither(World world) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[Who] AS 'Cousin(" + DE + ", " + FR
                    + ".[Nord]).Name' SELECT {[Measures].[Who]} ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Who")).isEmpty();
        }
    }
}
