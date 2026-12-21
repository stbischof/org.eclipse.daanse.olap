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
package org.eclipse.daanse.olap.itests.common.calcmember;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A total over a set in the slicer, and what the axis keeps under NON EMPTY.
 *
 * <pre>
 * P: All > p1 {a = 1, b = 2}, p2 {c = 4, d = 8}        Q: q1, q2, q3       Time: t1, t2
 * slicer: Aggregate({q1, q2})
 * </pre>
 *
 * Under NON EMPTY, Hierarchize, AddCalculatedMembers and DrillDownLevel keep parents and children on the
 * axis. Counting the descendants of the current member of the hierarchy the slicer's total stands in is an
 * error cell, as SSAS answers: the total stands for a set.
 */
class ParentsAndChildrenStayUnderATotalInTheSlicerTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(shop());

    private static World shop() {
        return World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("P", d -> d.hierarchy(h -> h.allMember("All P").level("Parent").level("Leaf")))
                    .dimension("Q", d -> d.hierarchy(h -> h.allMember("All Q").level("Q")))
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("T")))
                    .measure("Sold"))
            .build(), store -> {
                store.members("Q").add("q3");
                store.fact("Sales").at("P", "p1", "a").at("Q", "q1").at("Time", "t1").value("Sold", 1).add()
                        .fact("Sales").at("P", "p1", "b").at("Q", "q2").at("Time", "t1").value("Sold", 2).add()
                        .fact("Sales").at("P", "p2", "c").at("Q", "q1").at("Time", "t2").value("Sold", 4).add()
                        .fact("Sales").at("P", "p2", "d").at("Q", "q2").at("Time", "t2").value("Sold", 8).add();
            });
    }

    private static final String TOTAL = "WITH MEMBER [Q].[Q].[Two] AS 'Aggregate({[Q].[Q].[q1], [Q].[Q].[q2]})' ";
    private static final String UNDER = " FROM [Sales] WHERE ([Q].[Q].[Two])";

    /** Hierarchize keeps parents and children, in order, under NON EMPTY. */
    @Test
    void hierarchizeKeepsParentsAndChildren(World world) {
        String mdx = TOTAL + "SELECT {[Measures].[Sold]} ON 0, NON EMPTY Hierarchize({[P].[P].[Parent].Members, [P].[P].[Leaf].Members}) ON 1" + UNDER;

        assertThatMdx(world.run(mdx)).rows().hasNames("p1", "a", "b", "p2", "c", "d");
        assertThatMdx(world.run(mdx)).cell(on("P", "p1"), on("Measures", "Sold")).hasValue(3);
    }

    /**
     * AddCalculatedMembers keeps the members and adds the calculated one beside them -- the one on their
     * level: a member declared under the member for everything lies on the parents' level, a member declared
     * with the hierarchy alone lies on the top level and is not among them.
     */
    @Test
    void addCalculatedMembersKeepsThemAll(World world) {
        String mdx = TOTAL + "MEMBER [P].[P].[All P].[Both] AS '[P].[P].[p1] + [P].[P].[p2]' "
                + "SELECT {[Measures].[Sold]} ON 0, NON EMPTY AddCalculatedMembers([P].[P].[Parent].Members) ON 1" + UNDER;

        assertThatMdx(world.run(mdx)).rows().hasNames("p1", "p2", "Both");
        assertThatMdx(world.run(mdx)).cell(on("P", "Both"), on("Measures", "Sold")).hasValue(15);
    }

    /** DrillDownLevel keeps the parents and shows their children below them. */
    @Test
    void drillDownLevelKeepsParentsAndShowsTheirChildren(World world) {
        String mdx = TOTAL + "SELECT {[Measures].[Sold]} ON 0, NON EMPTY DrillDownLevel({[P].[P].[p1]}) ON 1" + UNDER;

        assertThatMdx(world.run(mdx)).rows().hasNames("p1", "a", "b");
    }

    /** Counting the descendants of the current member of the slicer's hierarchy: the arts differ. */
    @Test
    // Analysis Services: "The MDX function CURRENTMEMBER failed because the coordinate for the 'Category' attribute
    // contains a set."
    void countingDescendantsOfTheSlicersHierarchyIsAnErrorCell(World world) {
        String mdx = TOTAL + "MEMBER [Measures].[Below] AS 'Count(Descendants([Q].[Q].CurrentMember))' "
                + "SELECT {[Measures].[Below]} ON 0" + UNDER;

        // as for several members in the slicer, the cell that asks is an error with the SSAS words, as SSAS shows it
        assertThatMdx(world.run(mdx)).succeeded().cell(on("Measures", "Below"))
                .hasErrorContaining("CURRENTMEMBER failed because the coordinate for the '[Q].[Q]' hierarchy contains a set");
        // under OFF the alert is off for this form too
        try (World off = shop().config("currentMemberWithCompoundSlicerAlert", "OFF")) {
            Assertions.assertThat(off.run(mdx).succeeded()).isTrue();
        }
    }
}
