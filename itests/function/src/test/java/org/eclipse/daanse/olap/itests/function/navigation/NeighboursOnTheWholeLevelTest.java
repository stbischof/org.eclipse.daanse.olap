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
 * NextMember, PrevMember, Lead and Lag count along the whole level, across the borders of the parents, and
 * run into the null member instead of an error.
 *
 * <pre>
 * Geo               Amount      Channel (no All member)
 * All Geo             210       ├─ Web      carries every fact
 * ├─ North             60       └─ Shop     carries none
 * │  ├─ NORTH_1             10
 * │  ├─ N2             20
 * │  └─ NORTH_3             30
 * └─ South            150
 *    ├─ SOUTH_1             40
 *    ├─ SOUTH_2             50
 *    └─ SOUTH_3             60
 * </pre>
 */
class NeighboursOnTheWholeLevelTest {

    private static final String NORTH_1 = "[Geo].[Geo].[North].[N1]";
    private static final String NORTH_3 = "[Geo].[Geo].[North].[N3]";
    private static final String SOUTH_1 = "[Geo].[Geo].[South].[S1]";
    private static final String SOUTH_2 = "[Geo].[Geo].[South].[S2]";
    private static final String SOUTH_3 = "[Geo].[Geo].[South].[S3]";
    private static final String ALL = "[Geo].[Geo].[All Geo]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Region").level("City")))
                    .dimension("Channel", d -> d.hierarchy(h -> h.noAllMember().level("Channel")))
                    .measure("Amount"))
            .build(), store -> {
                store.fact("Sales").at("Geo", "North", "N1").at("Channel", "Web").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "North", "N2").at("Channel", "Web").value("Amount", 20).add()
                        .fact("Sales").at("Geo", "North", "N3").at("Channel", "Web").value("Amount", 30).add()
                        .fact("Sales").at("Geo", "South", "S1").at("Channel", "Web").value("Amount", 40).add()
                        .fact("Sales").at("Geo", "South", "S2").at("Channel", "Web").value("Amount", 50).add()
                        .fact("Sales").at("Geo", "South", "S3").at("Channel", "Web").value("Amount", 60).add();
                store.members("Channel").add("Shop");
            }));

    private static String nameOf(String expression) {
        return "WITH MEMBER [Measures].[Who] AS '" + expression + ".Name' SELECT {[Measures].[Who]} ON 0"
                + " FROM [Sales]";
    }

    @Nested
    class WhenTheNeighbourSitsUnderAnotherParent {

        @Test
        void theNextMemberCrossesThatBorder(World world) {
            thatSet(world, "{" + NORTH_3 + ".NextMember}").is(SOUTH_1);
        }

        @Test
        void thePreviousMemberCrossesItBack(World world) {
            thatSet(world, "{" + SOUTH_1 + ".PrevMember}").is(NORTH_3);
        }

        @Test
        void theCellOfTheNeighbourIsItsOwnValue(World world) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, {" + NORTH_3 + ".NextMember} ON 1"
                    + " FROM [Sales]")).values(40);
        }
    }

    @Nested
    class WhenTheDistanceIsGivenAsANumber {

        @Test
        void aDistanceOfZeroIsTheMemberItself(World world) {
            thatSet(world, "{" + SOUTH_2 + ".Lag(0)}").is(SOUTH_2);
            thatSet(world, "{" + SOUTH_2 + ".Lead(0)}").is(SOUTH_2);
        }

        @Test
        void leadingBackwardsIsLagging(World world) {
            thatSet(world, "{" + SOUTH_2 + ".Lead(-2)}").is(NORTH_3);
            thatSet(world, "{" + SOUTH_2 + ".Lag(2)}").is(NORTH_3);
        }

        @Test
        void aDistanceBeyondTheLevelEndsInTheNullMember(World world) {
            assertThatMdx(world.run(nameOf(SOUTH_3 + ".Lead(1)"))).cell(on("Measures", "Who")).isEmpty();
        }

        @Test
        void theSmallestIntegerEndsInTheNullMemberWithoutAnError(World world) {
            assertThatMdx(world.run(nameOf(SOUTH_2 + ".Lag(-2147483648)"))).succeeded()
                    .cell(on("Measures", "Who")).isEmpty();
        }
    }

    @Nested
    class WhenTheHierarchyHasNoAllMember {

        @Test
        void theRootsAreNeighboursOfEachOther(World world) {
            thatSet(world, "{[Channel].[Channel].[Web].NextMember}").is("[Channel].[Channel].[Shop]");
        }

        @Test
        void afterTheLastRootComesTheNullMember(World world) {
            assertThatMdx(world.run(nameOf("[Channel].[Channel].[Shop].NextMember")))
                    .cell(on("Measures", "Who")).isEmpty();
        }
    }

    @Nested
    class WhenTheMemberIsTheAllMember {

        @Test
        void itHasNoNeighbourOnItsOwnLevel(World world) {
            assertThatMdx(world.run(nameOf(ALL + ".NextMember"))).cell(on("Measures", "Who")).isEmpty();
        }
    }

    @Nested
    class WhenTheStartOfTheLevelIsPassed {

        @Test
        void thePreviousMemberOfTheFirstOneIsTheNullMember(World world) {
            assertThatMdx(world.run(nameOf(NORTH_1 + ".PrevMember"))).cell(on("Measures", "Who")).isEmpty();
        }
    }

    @Nested
    class WhenTheNullMemberIsTheInput {

        @Test
        void everyStepFromItStaysTheNullMember(World world) {
            assertThatMdx(world.run(nameOf(NORTH_1 + ".PrevMember.PrevMember"))).succeeded()
                    .cell(on("Measures", "Who")).isEmpty();
        }

        @Test
        void aTupleOverItHasAnEmptyCell(World world) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[Before] AS '([Measures].[Amount], " + NORTH_1
                    + ".PrevMember)' SELECT {[Measures].[Before]} ON 0 FROM [Sales]")).succeeded()
                    .cell(on("Measures", "Before")).isEmpty();
        }
    }

    @Nested
    class WhenAMeasureReadsTheValueOfTheMemberBefore {

        @Test
        void itCountsAlongTheLevelAcrossTheParents(World world) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[Before] AS '([Measures].[Amount], "
                    + "[Geo].[Geo].CurrentMember.PrevMember)' SELECT {[Measures].[Before]} ON 0,"
                    + " {" + NORTH_3 + ", " + SOUTH_1 + "} ON 1 FROM [Sales]")).values(20, 30);
        }

        @Test
        void theDistanceFormCountsTheSameWay(World world) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[Before] AS '([Measures].[Amount], "
                    + "[Geo].[Geo].CurrentMember.Lag(1))' SELECT {[Measures].[Before]} ON 0,"
                    + " {" + NORTH_3 + ", " + SOUTH_1 + "} ON 1 FROM [Sales]")).values(20, 30);
        }
    }
}
