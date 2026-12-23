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
 * Parent names the member one step up and Ascendants the member itself followed by every step up to the root,
 * in a hierarchy of levels as well as in one whose members nest within a single level.
 *
 * <pre>
 * Geo          Hours   Channel (no All member)   Staff (members nest)   Hours
 * All Geo       210    ├─ Direct         60      All Staff               210
 * └─ DE         210    │  └─ Web         60      └─ A                    210
 *    └─ North   210    └─ Indirect      150         ├─ B                  90
 *       └─ Jena 210       └─ Shop       150         │  └─ C               70
 *                                                   │     └─ D            40
 *                                                   └─ E                 110
 *                                                      └─ F               60
 * </pre>
 */
class ParentAndAscendantsTest {

    private static final String ALL_GEO = "[Geo].[Geo].[All Geo]";
    private static final String DE = "[Geo].[Geo].[DE]";
    private static final String NORTH = "[Geo].[Geo].[DE].[North]";
    private static final String JENA = "[Geo].[Geo].[DE].[North].[Jena]";
    private static final String DIRECT = "[Channel].[Channel].[Direct]";
    private static final String ALL_STAFF = "[Staff].[Staff].[All Staff]";
    private static final String A = "[Staff].[Staff].[A]";
    private static final String B = "[Staff].[Staff].[A].[B]";
    private static final String C = "[Staff].[Staff].[A].[B].[C]";
    private static final String D = "[Staff].[Staff].[A].[B].[C].[D]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Ops")
            .cube("Work", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("Region").level("City")))
                    .dimension("Channel", d -> d.hierarchy(h -> h.noAllMember().level("Group").level("Item")))
                    .dimension("Staff", d -> d.hierarchy(h -> h.parentChild().level("Staff")))
                    .measure("Hours"))
            .build(), store -> store
                    .fact("Work").at("Geo", "DE", "North", "Jena").at("Channel", "Direct", "Web")
                            .at("Staff", "A").value("Hours", 10).add()
                    .fact("Work").at("Geo", "DE", "North", "Jena").at("Channel", "Direct", "Web")
                            .at("Staff", "A", "B").value("Hours", 20).add()
                    .fact("Work").at("Geo", "DE", "North", "Jena").at("Channel", "Direct", "Web")
                            .at("Staff", "A", "B", "C").value("Hours", 30).add()
                    .fact("Work").at("Geo", "DE", "North", "Jena").at("Channel", "Indirect", "Shop")
                            .at("Staff", "A", "B", "C", "D").value("Hours", 40).add()
                    .fact("Work").at("Geo", "DE", "North", "Jena").at("Channel", "Indirect", "Shop")
                            .at("Staff", "A", "E").value("Hours", 50).add()
                    .fact("Work").at("Geo", "DE", "North", "Jena").at("Channel", "Indirect", "Shop")
                            .at("Staff", "A", "E", "F").value("Hours", 60).add()));

    private static String nameOf(String expression) {
        return "WITH MEMBER [Measures].[Who] AS '" + expression + ".Name' SELECT {[Measures].[Who]} ON 0"
                + " FROM [Work]";
    }

    @Nested
    class WhenTheMemberSitsOnTheFirstLevelOfAHierarchyWithAnAllMember {

        @Test
        void itsParentIsTheAllMember(World world) {
            thatSet(world, "{" + DE + ".Parent}").is(ALL_GEO);
        }

        @Test
        void theAllMemberHasNoParent(World world) {
            assertThatMdx(world.run(nameOf(ALL_GEO + ".Parent"))).cell(on("Measures", "Who")).isEmpty();
        }

        @Test
        void theNullMemberHasNoParentEither(World world) {
            assertThatMdx(world.run(nameOf(ALL_GEO + ".Parent.Parent"))).succeeded()
                    .cell(on("Measures", "Who")).isEmpty();
        }
    }

    @Nested
    class WhenTheHierarchyHasNoAllMember {

        @Test
        void aRootHasNoParent(World world) {
            assertThatMdx(world.run(nameOf(DIRECT + ".Parent"))).cell(on("Measures", "Who")).isEmpty();
        }

        @Test
        void aMemberBelowARootStillHasOne(World world) {
            thatSet(world, "{" + DIRECT + ".[Web].Parent}").is(DIRECT);
        }
    }

    @Nested
    class WhenAscendantsClimbsAHierarchyOfLevels {

        @Test
        void itStartsAtTheMemberAndEndsAtTheRoot(World world) {
            thatSet(world, "Ascendants(" + JENA + ")").is(JENA, NORTH, DE, ALL_GEO);
        }

        @Test
        void theRootIsItsOwnWholeAnswer(World world) {
            thatSet(world, "Ascendants(" + ALL_GEO + ")").is(ALL_GEO);
        }

        @Test
        void theNullMemberLeavesTheSetEmpty(World world) {
            thatSet(world, "Ascendants(" + ALL_GEO + ".Parent)").isEmpty();
        }
    }

    @Nested
    class WhenTheMembersNestWithinOneLevel {

        @Test
        void parentFollowsTheChainUpwards(World world) {
            thatSet(world, "{" + D + ".Parent, " + C + ".Parent, " + A + ".Parent}").is(C, B, ALL_STAFF);
        }

        @Test
        void ascendantsNamesEveryStepOfThatChain(World world) {
            thatSet(world, "Ascendants(" + D + ")").is(D, C, B, A, ALL_STAFF);
        }

        @Test
        void theMembersOfThatLevelComeInDepthFirstOrder(World world) {
            thatSet(world, "[Staff].[Staff].[Staff].Members").is(A, B, C, D, "[Staff].[Staff].[A].[E]",
                    "[Staff].[Staff].[A].[E].[F]");
        }
    }
}
