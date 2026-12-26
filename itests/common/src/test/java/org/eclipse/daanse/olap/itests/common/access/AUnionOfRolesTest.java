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
package org.eclipse.daanse.olap.itests.common.access;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A union of roles sees every member one of its roles sees, with the same value.
 *
 * <pre>
 * P: p1 > {l1 = 1, l2 = 2}, p2 > {l3 = 3, l4 = 4}
 * A: l1 only (rolled up in part)   B: l3 only   N: nothing at all
 * </pre>
 *
 * A with N is A; A with itself is A; A with B sees l1 and l3 and reads four at the top, in either order;
 * N with N sees no cube. A role that opens a cube and leaves a child hidden, joined with one that sees the
 * hierarchy whole, shows the whole thirty under the parent either way round.
 */
class AUnionOfRolesTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("P", d -> d.hierarchy(h -> h.allMember("All P").level("Parent").level("Leaf")))
                    .measure("Sold"))
            .role("A", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                    .hierarchy("[P].[P]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL).member("[P].[P].[p1].[l1]", Access.Member.ALL))))
            .role("B", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                    .hierarchy("[P].[P]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL).member("[P].[P].[p2].[l3]", Access.Member.ALL))))
            .role("N", r -> r.catalog(Access.Catalog.NONE))
            .role("Partly", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                    .hierarchy("[P].[P]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL)
                            .member("[P].[P].[p1]", Access.Member.ALL).member("[P].[P].[p1].[l2]", Access.Member.NONE))))
            .role("Whole", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL))
            .unionRole("AN", "A", "N").unionRole("AA", "A", "A").unionRole("AB", "A", "B").unionRole("BA", "B", "A").unionRole("NN", "N", "N")
            .unionRole("PartlyWhole", "Partly", "Whole").unionRole("WholePartly", "Whole", "Partly")
            .build(), store -> store
                    .fact("Sales").at("P", "p1", "l1").value("Sold", 1).add()
                    .fact("Sales").at("P", "p1", "l2").value("Sold", 2).add()
                    .fact("Sales").at("P", "p2", "l3").value("Sold", 3).add()
                    .fact("Sales").at("P", "p2", "l4").value("Sold", 4).add()));

    private static final String TOP = "SELECT {[Measures].[Sold]} ON 0 FROM [Sales]";
    private static final String LEAVES = "SELECT {[Measures].[Sold]} ON 0, [P].[P].[Leaf].Members ON 1 FROM [Sales]";

    /** A with a role that sees nothing is A. */
    @Test
    void aWithNothingIsA(World world) {
        assertThatMdx(world.run(LEAVES, "AN")).rows().hasNames("l1");
        assertThatMdx(world.run(TOP, "AN")).cell(on("Measures", "Sold")).hasValue(1);
    }

    /** A with itself is A. */
    @Test
    void aWithItselfIsA(World world) {
        assertThatMdx(world.run(LEAVES, "AA")).rows().hasNames("l1");
        assertThatMdx(world.run(TOP, "AA")).cell(on("Measures", "Sold")).hasValue(1);
    }

    /** A with B sees what either sees, in either order, and reads the sum of both at the top. */
    @Test
    void aWithBSeesWhatEitherSeesInEitherOrder(World world) {
        for (String union : new String[] { "AB", "BA" }) {
            assertThatMdx(world.run(LEAVES, union)).rows().hasNames("l1", "l3");
            assertThatMdx(world.run(TOP, union)).cell(on("Measures", "Sold")).hasValue(4);
        }
    }

    /** Nothing with nothing sees no cube. */
    @Test
    void nothingWithNothingSeesNoCube(World world) {
        MdxAssert.that(world.connection("NN"), TOP).fails();
    }

    /** A role hiding a child, joined with one seeing the hierarchy whole, shows the whole under the parent. */
    @Test
    void aHiddenChildJoinedWithTheWholeShowsTheWhole(World world) {
        String parent = "SELECT {[Measures].[Sold]} ON 0, {[P].[P].[p1]} ON 1 FROM [Sales]";

        assertThatMdx(world.run(parent, "Partly")).cell(on("P", "p1"), on("Measures", "Sold")).hasValue(1);
        for (String union : new String[] { "PartlyWhole", "WholePartly" }) {
            assertThatMdx(world.run(parent, union)).cell(on("P", "p1"), on("Measures", "Sold")).hasValue(3);
        }
    }
}
