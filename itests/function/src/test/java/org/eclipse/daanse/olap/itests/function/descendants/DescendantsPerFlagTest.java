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
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Descendants cuts a hierarchy at a level or at a distance and the flag says which side of the cut comes
 * back, always in hierarchy order with a parent before its children.
 *
 * <pre>
 * Geo                Amount      Staff (members nest)
 * All Geo             100        All Staff       100
 * └─ DE               100        └─ A            100
 *    ├─ North          30           ├─ B          40
 *    │  ├─ N1          10           │  └─ C       40
 *    │  └─ N2          20           ├─ D          20
 *    ├─ South          70           └─ E          40
 *    │  ├─ S1          30
 *    │  └─ S2          40
 *    └─ East        (no fact, no city)
 * </pre>
 */
class DescendantsPerFlagTest {

    private static final String ALL = "[Geo].[Geo].[All Geo]";
    private static final String DE = "[Geo].[Geo].[DE]";
    private static final String NORTH = "[Geo].[Geo].[DE].[North]";
    private static final String SOUTH = "[Geo].[Geo].[DE].[South]";
    private static final String EAST = "[Geo].[Geo].[DE].[East]";
    private static final String N1 = "[Geo].[Geo].[DE].[North].[N1]";
    private static final String N2 = "[Geo].[Geo].[DE].[North].[N2]";
    private static final String S1 = "[Geo].[Geo].[DE].[South].[S1]";
    private static final String S2 = "[Geo].[Geo].[DE].[South].[S2]";
    private static final String REGION = "[Geo].[Geo].[Region]";
    private static final String CITY = "[Geo].[Geo].[City]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("Region").level("City")))
                    .dimension("Staff", d -> d.hierarchy(h -> h.parentChild().level("Staff")))
                    .measure("Amount"))
            .build(), store -> {
                store.fact("Sales").at("Geo", "DE", "North", "N1").at("Staff", "A", "B", "C")
                        .value("Amount", 10).add()
                        .fact("Sales").at("Geo", "DE", "North", "N2").at("Staff", "A", "D")
                        .value("Amount", 20).add()
                        .fact("Sales").at("Geo", "DE", "South", "S1").at("Staff", "A", "B", "C")
                        .value("Amount", 30).add()
                        .fact("Sales").at("Geo", "DE", "South", "S2").at("Staff", "A", "E")
                        .value("Amount", 40).add();
                store.members("Geo").add("DE", "East");
            }));

    private static String cutAtTheRegionLevel(String flag) {
        return "Descendants(" + DE + ", " + REGION + ", " + flag + ")";
    }

    private static String cutOneStepDown(String flag) {
        return "Descendants(" + DE + ", 1, " + flag + ")";
    }

    @Nested
    class WhenTheCutIsNamedByItsLevel {

        @Test
        void withoutAFlagOnlyTheCutItselfComesBack(World world) {
            thatSet(world, "Descendants(" + DE + ", " + REGION + ")").is(NORTH, SOUTH, EAST);
        }

        @Test
        void selfIsThatSameAnswer(World world) {
            thatSet(world, cutAtTheRegionLevel("SELF")).is(NORTH, SOUTH, EAST);
        }

        @Test
        void beforeStopsAboveTheCut(World world) {
            thatSet(world, cutAtTheRegionLevel("BEFORE")).is(DE);
        }

        @Test
        void afterStartsBelowTheCut(World world) {
            thatSet(world, cutAtTheRegionLevel("AFTER")).is(N1, N2, S1, S2);
        }

        @Test
        void selfAndBeforeJoinsBothSidesAboveTheCut(World world) {
            thatSet(world, cutAtTheRegionLevel("SELF_AND_BEFORE")).is(DE, NORTH, SOUTH, EAST);
        }

        @Test
        void selfAndAfterJoinsBothSidesBelowIt(World world) {
            thatSet(world, cutAtTheRegionLevel("SELF_AND_AFTER")).is(NORTH, N1, N2, SOUTH, S1, S2, EAST);
        }

        @Test
        void beforeAndAfterLeavesTheCutOut(World world) {
            thatSet(world, cutAtTheRegionLevel("BEFORE_AND_AFTER")).is(DE, N1, N2, S1, S2);
        }

        @Test
        void selfBeforeAfterKeepsEveryStep(World world) {
            thatSet(world, cutAtTheRegionLevel("SELF_BEFORE_AFTER")).is(DE, NORTH, N1, N2, SOUTH, S1, S2, EAST);
        }

        @Test
        void theMemberAloneIsTheWholeBranch(World world) {
            thatSet(world, "Descendants(" + DE + ")").is(DE, NORTH, N1, N2, SOUTH, S1, S2, EAST);
        }
    }

    @Nested
    class WhenTheCutIsNamedByADistance {

        @Test
        void oneStepDownMeetsTheSameMembersAsTheLevelDoes(World world) {
            thatSet(world, cutOneStepDown("SELF")).is(NORTH, SOUTH, EAST);
        }

        @Test
        void noStepAtAllIsTheMemberItself(World world) {
            thatSet(world, "Descendants(" + DE + ", 0)").is(DE);
        }

        /**
         * A distance past the deepest level stands for it, as Analysis Services answers (a category at distance 3 or
         * 5 gives its products of distance 2).
         */
        @Test
        void aStepBeyondTheDeepestLevelMeetsTheDeepest(World world) {
            thatSet(world, "Descendants(" + DE + ", 5, SELF)").is(N1, N2, S1, S2);
        }

        @Test
        void aStepBackwardsMeetsNobodyEither(World world) {
            thatSet(world, "Descendants(" + DE + ", -1, SELF)").isEmpty();
        }

        @Disabled("Expected: an empty distance meets nobody and the query still answers with the empty set."
                + " Today: the query is refused with \"Function does not support NULL member parameter\", because"
                + " the compiler refuses NULL wherever a level or a distance belongs, and it does so for every"
                + " function alike. Whether NULL as an argument should mean an empty answer here is a question"
                + " about what NULL means, not about this function.")
        @Test
        void anEmptyDistanceMeetsNobodyInsteadOfFailing(World world) {
            thatSet(world, "Descendants(" + DE + ", NULL, SELF)").isEmpty();
        }
    }

    @Nested
    class WhenTheCutStartsAtTheAllMember {

        @Test
        void aDistanceReachesTheMembersOfThatLevel(World world) {
            thatSet(world, "Descendants(" + ALL + ", 2)").is(NORTH, SOUTH, EAST);
        }

        @Test
        void nonEmptyDropsTheRegionWithoutFacts(World world) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY Descendants(" + ALL
                    + ", 2) ON 1 FROM [Sales]")).succeeded().rows().hasUniqueNames(NORTH, SOUTH);
        }
    }

    @Nested
    class WhenASetStandsWhereAMemberIsExpected {

        @Test
        void eachElementIsAnsweredInTheOrderItWasGiven(World world) {
            thatSet(world, "Descendants({" + SOUTH + ", " + NORTH + "}, " + CITY + ")").is(S1, S2, N1, N2);
        }

        @Test
        void aSetThatTurnsOutEmptyAnswersWithNobody(World world) {
            thatSet(world, "Descendants(Filter(" + DE + ".Children, [Measures].[Amount] > 1000), " + CITY + ")")
                    .isEmpty();
        }
    }

    @Nested
    class WhenTheMembersNestWithinOneLevel {

        @Test
        void theCutFollowsTheChainOfParents(World world) {
            thatSet(world, "Descendants([Staff].[Staff].[A], 1)").is("[Staff].[Staff].[A].[B]",
                    "[Staff].[Staff].[A].[D]", "[Staff].[Staff].[A].[E]");
        }

        @Test
        void theWholeBranchKeepsAParentBeforeItsChildren(World world) {
            thatSet(world, "Descendants([Staff].[Staff].[A])").is("[Staff].[Staff].[A]",
                    "[Staff].[Staff].[A].[B]", "[Staff].[Staff].[A].[B].[C]", "[Staff].[Staff].[A].[D]",
                    "[Staff].[Staff].[A].[E]");
        }
    }
}
