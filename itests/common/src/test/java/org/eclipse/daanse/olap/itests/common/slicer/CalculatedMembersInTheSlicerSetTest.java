/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.common.slicer;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A calculated member inside the slicer set stands for the members it covers.
 *
 * <pre>
 * Part            Amount        Line   Amount
 * └─ All Part       20          g1       10
 *    ├─ A            7          g2       10
 *    │  ├─ a1        3   (g1)
 *    │  └─ a2        4   (g2)
 *    ├─ B           11
 *    │  ├─ b1        5   (g1)
 *    │  └─ b2        6   (g2)
 *    └─ C            2
 *       └─ c1        2   (g1)
 *
 * Both = Aggregate({a1, a2}) = 7        Step = a1 - a2 = -1
 * </pre>
 */
class CalculatedMembersInTheSlicerSetTest {

    private static final String A1 = "[Part].[Part].[A].[a1]";
    private static final String A2 = "[Part].[Part].[A].[a2]";
    private static final String B1 = "[Part].[Part].[B].[b1]";
    private static final String BOTH = "[Part].[Part].[Both]";
    private static final String AMOUNT = "{[Measures].[Amount]}";
    private static final String STEP = "MEMBER [Part].[Part].[Step] AS '" + A1 + " - " + A2 + "'";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Part", d -> d.hierarchy(h -> h.level("Group").level("Item")))
                    .dimension("Line", d -> d.hierarchy(h -> h.level("Line")))
                    .calculatedMember("Both", "Aggregate({" + A1 + ", " + A2 + "})",
                            m -> m.hierarchy("[Part].[Part]"))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Part", "A", "a1").at("Line", "g1").value("Amount", 3).add()
                    .fact("Sales").at("Part", "A", "a2").at("Line", "g2").value("Amount", 4).add()
                    .fact("Sales").at("Part", "B", "b1").at("Line", "g1").value("Amount", 5).add()
                    .fact("Sales").at("Part", "B", "b2").at("Line", "g2").value("Amount", 6).add()
                    .fact("Sales").at("Part", "C", "c1").at("Line", "g1").value("Amount", 2).add()));

    private static QueryOutcome slicedBy(World world, String slicer) {
        return world.run("SELECT " + AMOUNT + " ON 0 FROM [Sales] WHERE " + slicer);
    }

    @Test
    void anAggregateMemberAloneCoversTheMembersOfItsSet(World world) {
        assertThatMdx(slicedBy(world, "{" + BOTH + "}")).succeeded()
                .cell(on("Measures", "Amount")).hasValue(7);
    }

    @Test
    void anAggregateMemberBesideAnOrdinaryMemberCoversBoth(World world) {
        assertThatMdx(slicedBy(world, "{" + BOTH + ", " + B1 + "}")).succeeded()
                .cell(on("Measures", "Amount")).hasValue(12);
    }

    @Test
    void theSlicerAxisListsTheCalculatedMemberAsItWasNamed(World world) {
        assertThatMdx(slicedBy(world, "{" + BOTH + ", " + B1 + "}")).slicer().hasPositions(2)
                .hasUniqueNames(BOTH, B1);
    }

    @Test
    void aNamedSetAroundTheSameMembersShowsTheSameValue(World world) {
        QueryOutcome run = world.run("WITH SET [Mixed] AS '{" + BOTH + ", " + B1 + "}'"
                + " SELECT " + AMOUNT + " ON 0 FROM [Sales] WHERE [Mixed]");

        assertThatMdx(run).succeeded().cell(on("Measures", "Amount")).hasValue(12);
    }

    @Test
    void aCrossProductWithASecondHierarchyNarrowsWhatTheMemberCovers(World world) {
        assertThatMdx(slicedBy(world, "CrossJoin({" + BOTH + "}, {[Line].[Line].[g1]})")).succeeded()
                .cell(on("Measures", "Amount")).hasValue(3);
    }

    @Test
    void aMemberDefinedInTheQueryCoversTheSameMembersAsOneOfTheCube(World world) {
        QueryOutcome run = world.run("WITH MEMBER [Part].[Part].[Pair] AS"
                + " 'Aggregate({" + A1 + ", " + A2 + "})'"
                + " SELECT " + AMOUNT + " ON 0 FROM [Sales] WHERE {[Part].[Part].[Pair], " + B1 + "}");

        assertThatMdx(run).succeeded().cell(on("Measures", "Amount")).hasValue(12);
    }

    @Nested
    class WhenTheSetHoldsAMemberThatIsNoAggregate {

        /** Beside other members it is refused in the words of Analysis Services. */
        @Test
        void besideOtherMembersItIsRefused(World world) {
            MdxAssert.that(world, "WITH " + STEP
                    + " SELECT " + AMOUNT + " ON 0 FROM [Sales] WHERE {[Part].[Part].[Step], " + B1 + "}")
                    .fails().withMessageContaining("A set has been encountered that cannot contain calculated members.");
        }

        @Test
        void itAloneInTheSlicerShowsItsOwnValue(World world) {
            QueryOutcome run = world.run("WITH " + STEP
                    + " SELECT " + AMOUNT + " ON 0 FROM [Sales] WHERE {[Part].[Part].[Step]}");

            assertThatMdx(run).succeeded().cell(on("Measures", "Amount")).hasValue(-1);
        }
    }
}
