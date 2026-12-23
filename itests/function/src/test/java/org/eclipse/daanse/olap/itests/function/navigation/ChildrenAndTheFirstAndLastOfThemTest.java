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
 * Children hands out the children of a member in hierarchy order, FirstChild and LastChild the ends of that
 * list.
 *
 * <pre>
 * Geo                Amount      Channel
 * All Geo             155        ├─ Web
 * ├─ North             60        ├─ Shop
 * │  ├─ N1             10        └─ Mail
 * │  ├─ N2             20
 * │  └─ N3             30
 * ├─ South             90
 * │  ├─ S1             40
 * │  └─ S2             50
 * └─ East               5        (a region that has no city)
 * </pre>
 */
class ChildrenAndTheFirstAndLastOfThemTest {

    private static final String ALL = "[Geo].[Geo].[All Geo]";
    private static final String NORTH = "[Geo].[Geo].[North]";
    private static final String SOUTH = "[Geo].[Geo].[South]";
    private static final String EAST = "[Geo].[Geo].[East]";
    private static final String N1 = "[Geo].[Geo].[North].[N1]";
    private static final String N3 = "[Geo].[Geo].[North].[N3]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Region").level("City")))
                    .dimension("Channel", d -> d.hierarchy(h -> h.level("Channel")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "North", "N1").at("Channel", "Web").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "North", "N2").at("Channel", "Shop").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "North", "N3").at("Channel", "Mail").value("Amount", 30).add()
                    .fact("Sales").at("Geo", "South", "S1").at("Channel", "Web").value("Amount", 40).add()
                    .fact("Sales").at("Geo", "South", "S2").at("Channel", "Shop").value("Amount", 50).add()
                    .fact("Sales").at("Geo", "East").at("Channel", "Mail").value("Amount", 5).add()));

    @Nested
    class WhenTheMemberHasChildren {

        @Test
        void childrenComeInHierarchyOrder(World world) {
            thatSet(world, NORTH + ".Children").is(N1, "[Geo].[Geo].[North].[N2]", N3);
        }

        @Test
        void theFirstAndTheLastOfThemAreTheEndsOfThatList(World world) {
            thatSet(world, "{" + NORTH + ".FirstChild, " + NORTH + ".LastChild}").is(N1, N3);
        }

        @Test
        void aChildCarriesTheValueOfItsOwnFacts(World world) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, " + NORTH + ".Children ON 1 FROM [Sales]"))
                    .values(10, 20, 30);
        }
    }

    @Nested
    class WhenTheMemberIsTheAllMember {

        @Test
        void itsChildrenAreTheRegions(World world) {
            thatSet(world, ALL + ".Children").is(NORTH, SOUTH, EAST);
        }

        @Test
        void theFirstAndTheLastRegionAreTheEndsOfThatList(World world) {
            thatSet(world, "{" + ALL + ".FirstChild, " + ALL + ".LastChild}").is(NORTH, EAST);
        }
    }

    @Nested
    class WhenTheMemberIsALeaf {

        @Test
        void itHasNoChildren(World world) {
            thatSet(world, N1 + ".Children").isEmpty();
        }

        @Test
        void theFirstAndTheLastChildAreTheNullMember(World world) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[First] AS '" + N1 + ".FirstChild.Name'"
                    + " MEMBER [Measures].[Last] AS '" + N1 + ".LastChild.Name'"
                    + " SELECT {[Measures].[First], [Measures].[Last]} ON 0 FROM [Sales]")).softly(s -> {
                        s.cell(on("Measures", "First")).isEmpty();
                        s.cell(on("Measures", "Last")).isEmpty();
                    });
        }

        @Test
        void thatNullMemberTakesNoPositionOnAnAxis(World world) {
            thatSet(world, "{" + N1 + ".FirstChild}").isEmpty();
        }
    }

    @Nested
    class WhenTheMemberIsAboveTheLowestLevelButHasNoChild {

        @Test
        void itHasNoChildrenEither(World world) {
            thatSet(world, EAST + ".Children").isEmpty();
        }

        @Test
        void aCrossjoinWithThoseChildrenLeavesTheAxisWithoutPositions(World world) {
            assertThatMdx(world.run("SELECT CrossJoin(" + EAST + ".Children, [Channel].[Channel].Members) ON 0"
                    + " FROM [Sales]")).succeeded().columns().isEmpty();
        }
    }

    @Nested
    class WhenTheMemberIsCalculated {

        private static final String TOP = "WITH MEMBER " + ALL + ".[Both] AS 'Aggregate({" + NORTH + ", " + SOUTH
                + "})' ";
        private static final String INNER = "WITH MEMBER " + NORTH + ".[Head] AS 'Aggregate({" + N1 + "})' ";

        @Test
        void aCalculatedMemberOnTheTopLevelHasNoChildren(World world) {
            assertThatMdx(world.run(TOP + "SELECT " + ALL + ".[Both].Children ON 0 FROM [Sales]"))
                    .succeeded().columns().isEmpty();
        }

        @Test
        void aCalculatedMemberUnderAParentHasNoChildren(World world) {
            assertThatMdx(world.run(INNER + "SELECT " + NORTH + ".[Head].Children ON 0 FROM [Sales]"))
                    .succeeded().columns().isEmpty();
        }
    }

    @Nested
    class WhenAHierarchyStandsWhereAMemberIsExpected {

        @Test
        void itsDefaultMemberAnswersForIt(World world) {
            thatSet(world, "[Geo].[Geo].Children").is(NORTH, SOUTH, EAST);
        }
    }

    @Nested
    class WhenTheChildrenOfALeafJoinTheAllMember {

        @Test
        void nonEmptyLeavesOnlyTheAllRowWithTheWholeAmount(World world) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY Union(" + N1 + ".Children, {"
                    + ALL + "}) ON 1 FROM [Sales]")).softly(s -> {
                        s.rows().hasUniqueNames(ALL);
                        s.cell(on("Geo", "All Geo"), on("Measures", "Amount")).hasValue(155);
                    });
        }
    }
}
