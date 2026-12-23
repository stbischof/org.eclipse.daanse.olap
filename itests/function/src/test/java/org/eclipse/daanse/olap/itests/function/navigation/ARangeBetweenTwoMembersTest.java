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

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A range between two members of one level holds every member of that level between them, the two ends
 * included, across the borders of parents and grandparents.
 *
 * <pre>
 * Geo              Amount
 * All Geo            360
 * ├─ DE              180
 * │  ├─ North         60      ├─ J  20   └─ E  40
 * │  └─ South        120      ├─ M  50   └─ P  70
 * └─ FR              180
 *    ├─ Nord          80      ├─ L  30   └─ R  50
 *    └─ Sud          100      ├─ N  40   └─ C  60
 * </pre>
 */
class ARangeBetweenTwoMembersTest {

    private static final String ALL = "[Geo].[Geo].[All Geo]";
    private static final String J = "[Geo].[Geo].[DE].[North].[J]";
    private static final String E = "[Geo].[Geo].[DE].[North].[E]";
    private static final String M = "[Geo].[Geo].[DE].[South].[M]";
    private static final String P = "[Geo].[Geo].[DE].[South].[P]";
    private static final String L = "[Geo].[Geo].[FR].[Nord].[L]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("Region").level("City")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "DE", "North", "J").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "DE", "North", "E").value("Amount", 40).add()
                    .fact("Sales").at("Geo", "DE", "South", "M").value("Amount", 50).add()
                    .fact("Sales").at("Geo", "DE", "South", "P").value("Amount", 70).add()
                    .fact("Sales").at("Geo", "FR", "Nord", "L").value("Amount", 30).add()
                    .fact("Sales").at("Geo", "FR", "Nord", "R").value("Amount", 50).add()
                    .fact("Sales").at("Geo", "FR", "Sud", "N").value("Amount", 40).add()
                    .fact("Sales").at("Geo", "FR", "Sud", "C").value("Amount", 60).add()));

    @Nested
    class WhenTheEndsSitUnderDifferentGrandparents {

        @Test
        void theRangeHoldsEveryMemberOfTheLevelBetweenThem(World world) {
            thatSet(world, J + " : " + L).is(J, E, M, P, L);
        }

        @Test
        void eachOfThemKeepsItsOwnValue(World world) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, " + J + " : " + L + " ON 1 FROM [Sales]"))
                    .values(20, 40, 50, 70, 30);
        }
    }

    @Nested
    class WhenBothEndsAreTheSameMember {

        @Test
        void theRangeHoldsOnlyThatMember(World world) {
            thatSet(world, J + " : " + J).is(J);
        }
    }

    @Nested
    class WhenTheSecondEndComesBeforeTheFirst {

        @Test
        void theRangeIsTheSameAscendingList(World world) {
            thatSet(world, L + " : " + J).is(J, E, M, P, L);
        }
    }

    @Nested
    class WhenAHierarchyStandsAtOneEnd {

        @Test
        void itsDefaultMemberAnswersForIt(World world) {
            thatSet(world, "[Geo].[Geo] : " + ALL).is(ALL);
        }
    }

    /**
     * An end that is the null member is open, as Analysis Services reads it: the range runs from the start of the
     * level, or to its end. Mondrian gave the empty set.
     */
    @Nested
    class WhenOneEndTurnsOutToBeTheNullMember {

        @Test
        void theRangeRunsFromTheStartOfTheLevel(World world) {
            thatSet(world, J + ".PrevMember : " + L).is(J, E, M, P, L);
        }

        @Test
        void theRangeRunsToTheEndOfTheLevel(World world) {
            thatSet(world, L + " : [Geo].[Geo].[FR].[Sud].[C].NextMember").is(L, "[Geo].[Geo].[FR].[Nord].[R]",
                    "[Geo].[Geo].[FR].[Sud].[N]", "[Geo].[Geo].[FR].[Sud].[C]");
        }

        @Test
        void twoNullEndsHoldNoMember(World world) {
            thatSet(world, J + ".PrevMember : [Geo].[Geo].[FR].[Sud].[C].NextMember").isEmpty();
        }
    }

    @Nested
    class WhenOneEndIsWrittenAsTheEmptyLiteral {

        /** As a cube's script writes it: a member, a colon and Null. */
        @Test
        void theRangeRunsToTheEndOfTheLevel(World world) {
            thatSet(world, P + " : NULL").is(P, L, "[Geo].[Geo].[FR].[Nord].[R]", "[Geo].[Geo].[FR].[Sud].[N]",
                    "[Geo].[Geo].[FR].[Sud].[C]");
        }

        @Test
        @Disabled("Expected: NULL : L runs from the start of the level to L (Analysis Services). Today: validation"
                + " refuses the query because it cannot work out the type of the range from a NULL in front.")
        void theRangeRunsFromTheStartOfTheLevel(World world) {
            thatSet(world, "NULL : " + L).is(J, E, M, P, L);
        }
    }

    @Nested
    class WhenTheRangeIsGivenAName {

        @Test
        void thatNameCarriesItOntoAnAxisWithoutBrackets(World world) {
            assertThatMdx(world.run("WITH SET [Band] AS " + J + " : " + P
                    + " SELECT [Band] ON 0 FROM [Sales]")).succeeded()
                    .columns().hasUniqueNames(J, E, M, P);
        }
    }
}
