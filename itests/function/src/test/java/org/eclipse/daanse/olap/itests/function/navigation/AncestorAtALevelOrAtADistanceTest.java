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
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Ancestor names one step up, given as a level or as a distance, and Ancestors names the whole way up, the
 * nearest step first.
 */
class AncestorAtALevelOrAtADistanceTest {

    private static final String ALL_GEO = "[Geo].[Geo].[All Geo]";
    private static final String DE = "[Geo].[Geo].[DE]";
    private static final String EAST = "[Geo].[Geo].[DE].[East]";
    private static final String JENA = "[Geo].[Geo].[DE].[East].[Jena]";
    private static final String COUNTRY = "[Geo].[Geo].[Country]";
    private static final String CITY = "[Geo].[Geo].[City]";
    private static final String ALL_STAFF = "[Staff].[Staff].[All Staff]";
    private static final String A = "[Staff].[Staff].[A]";
    private static final String B = "[Staff].[Staff].[A].[B]";
    private static final String C = "[Staff].[Staff].[A].[B].[C]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Ops")
            .description("A team in Jena, in the east of Germany, whose staff reports up from C to B to A.")
            .cube("Work", c -> c.description("The hours the team worked, by place and by person.")
                    .dimension("Geo", d -> d.description("Country, region and city of the work.")
                            .hierarchy(h -> h.level("Country").level("Region").level("City")))
                    .dimension("Staff", d -> d.description("Who reports to whom.")
                            .hierarchy(h -> h.parentChild().level("Staff")))
                    .measure("Hours", m -> m.description("The hours worked.")))
            .build(), store -> store
                    .fact("Work").at("Geo", "DE", "East", "Jena").at("Staff", "A", "B", "C")
                            .value("Hours", 100).add()));

    private static String nameOf(String expression) {
        return "WITH MEMBER [Measures].[Who] AS '" + expression + ".Name' SELECT {[Measures].[Who]} ON 0"
                + " FROM [Work]";
    }

    @Nested
    class WhenTheStepIsGivenAsALevel {

        @Test
        void theAncestorSitsOnThatLevel(World world) {
            thatSet(world, "{Ancestor(" + JENA + ", " + COUNTRY + ")}").is(DE);
        }

        @Test
        void theOwnLevelGivesTheMemberItself(World world) {
            thatSet(world, "{Ancestor(" + JENA + ", " + CITY + ")}").is(JENA);
        }

        @Test
        void aLevelBelowTheMemberGivesTheNullMember(World world) {
            assertThatMdx(world.run(nameOf("Ancestor(" + DE + ", " + CITY + ")")))
                    .cell(on("Measures", "Who")).hasText("#null");
        }
    }

    @Nested
    class WhenTheStepIsGivenAsADistance {

        @Test
        void zeroIsTheMemberItselfAndOneIsItsParent(World world) {
            thatSet(world, "{Ancestor(" + JENA + ", 0), Ancestor(" + JENA + ", 1)}").is(JENA, EAST);
        }

        @Test
        void theDistanceToTheTopReachesTheAllMember(World world) {
            thatSet(world, "{Ancestor(" + JENA + ", 3)}").is(ALL_GEO);
        }

        @Test
        void theDistanceMayBeWorkedOut(World world) {
            thatSet(world, "{Ancestor(" + JENA + ", 1 + 1)}").is(DE);
        }

        @Test
        void aNegativeDistanceGivesTheNullMember(World world) {
            assertThatMdx(world.run(nameOf("Ancestor(" + JENA + ", -1)")))
                    .cell(on("Measures", "Who")).hasText("#null");
        }

        @Test
        void aDistanceBeyondTheTopGivesTheNullMember(World world) {
            assertThatMdx(world.run(nameOf("Ancestor(" + JENA + ", 7)")))
                    .cell(on("Measures", "Who")).hasText("#null");
        }

        @Test
        void anEmptyDistanceGivesTheNullMember(World world) {
            assertThatMdx(world.run(nameOf("Ancestor(" + JENA + ", NULL)"))).succeeded()
                    .cell(on("Measures", "Who")).hasText("#null");
        }
    }

    /**
     * {@code Ancestors} is the set of the one ancestor at a level or at a distance, as SSAS answers it ("the
     * ancestor at the specified distance") -- Mondrian gave every ancestor up to there.
     */
    @Nested
    class WhenTheAncestorsSetIsAsked {

        @Test
        void theLevelFormHoldsTheAncestorOnThatLevel(World world) {
            thatSet(world, "Ancestors(" + JENA + ", " + COUNTRY + ")").is(DE);
        }

        @Test
        void theDistanceFormHoldsTheAncestorThatManyStepsUp(World world) {
            thatSet(world, "Ancestors(" + JENA + ", 2)").is(DE);
        }

        @Test
        void aDistanceBeyondTheTopGivesNothing(World world) {
            thatSet(world, "Ancestors(" + JENA + ", 7)").isEmpty();
        }
    }

    @Nested
    class WhenTheMembersNestWithinOneLevel {

        @Test
        void theDistanceCountsThatChain(World world) {
            thatSet(world, "{Ancestor(" + C + ", 1), Ancestor(" + C + ", 2), Ancestor(" + C + ", 3)}")
                    .is(B, A, ALL_STAFF);
        }

        @Test
        void theAncestorsSetHoldsTheOneAtThatDistance(World world) {
            thatSet(world, "Ancestors(" + C + ", 2)").is(A);
        }
    }
}
