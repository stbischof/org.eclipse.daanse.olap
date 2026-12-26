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

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.api.access.HierarchyAccess;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.CatalogBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * What a union of roles keeps of its roles: a part hidden below a member, a chain of unions, a cube one
 * role locks, and the sight of the union a context uses right now.
 */
class WhatAUnionKeepsOfItsRolesTest {

    /** A role seeing nothing, joined with one that opens one region: the country reports a hidden part. */
    @Test
    void aUnionWithOneRegionOpenReportsAHiddenPartUnderTheCountry() {
        try (World world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("Region"))).measure("Sold"))
                .role("N", r -> r.catalog(Access.Catalog.NONE))
                .role("B", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL).member("[Geo].[Geo].[Land].[R1]", Access.Member.ALL))))
                .unionRole("NB", "N", "B").build(), store -> store
                .fact("Sales").at("Geo", "Land", "R1").value("Sold", 10).add()
                .fact("Sales").at("Geo", "Land", "R2").value("Sold", 20).add())) {
            Member land = world.member("[Geo].[Geo].[Land]");
            HierarchyAccess access = world.connection("NB").getRole().getAccessDetails(land.getHierarchy());

            assertThat(access).isNotNull();
            assertThat(access.hasInaccessibleDescendants(land)).isTrue();
            assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, {[Geo].[Geo].[Land]} ON 1 FROM [Sales]", "NB"))
                    .cell(on("Geo", "Land"), on("Measures", "Sold")).hasValue(10);
        }
    }

    /** A union of a union, also beside one of its own roles, has the rights of all the roles involved. */
    @Test
    void aUnionOfAUnionHasTheRightsOfAllRolesInvolved() {
        try (World world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country"))).measure("Sold"))
                .role("R", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL).member("[Geo].[Geo].[L1]", Access.Member.ALL))))
                .unionRole("U1", "R").unionRole("U2", "U1").unionRole("U3", "U1", "R").build(), store -> store
                .fact("Sales").at("Geo", "L1").value("Sold", 1).add()
                .fact("Sales").at("Geo", "L2").value("Sold", 2).add())) {
            for (String role : new String[] { "R", "U1", "U2", "U3" }) {
                assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]", role)).rows().hasNames("L1");
                assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0 FROM [Sales]", role)).cell(on("Measures", "Sold")).hasValue(1);
            }
        }
    }

    /** A cube one role locks stays locked, a member grant inside it notwithstanding; the other cube opens. */
    @Test
    void aCubeOneRoleLocksStaysLocked() {
        try (World world = World.of(Olap.catalog("Shop")
                .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                .cube("A", c -> c.dimension("H").measure("m1").measure("m2"))
                .cube("B", c -> c.dimension("H").measure("m1").measure("m2"))
                .role("One", r -> r.catalog(Access.Catalog.NONE).cube("A", Access.Cube.NONE, g -> g
                        .hierarchy("[Measures]", Access.Hierarchy.CUSTOM, h -> h.member("[Measures].[m1]", Access.Member.ALL))))
                .role("Two", r -> r.catalog(Access.Catalog.NONE).cube("B", Access.Cube.ALL))
                .unionRole("OneTwo", "One", "Two").build(), store -> store
                .fact("A").at("H", "x").value("m1", 1).value("m2", 2).add()
                .fact("B").at("H", "x").value("m1", 4).value("m2", 8).add())) {
            MdxAssert.that(world.connection("OneTwo"), "SELECT {[Measures].[m1]} ON 0 FROM [A]").fails();
            assertThatMdx(world.run("SELECT {[Measures].[m1]} ON 0 FROM [B]", "OneTwo")).cell(on("Measures", "m1")).hasValue(4);
        }
    }

    /** The same context used with two unions in turn shows, each time, the members of the current union. */
    @Test
    void theSameContextUsedWithTwoUnionsShowsTheCurrentOnesMembers() {
        try (World world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H"))).measure("Sold"))
                .role("N", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g.hierarchy("[H].[H]", Access.Hierarchy.NONE)))
                .role("A", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[H].[H]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL).member("[H].[H].[a]", Access.Member.ALL))))
                .role("B", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[H].[H]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL).member("[H].[H].[b]", Access.Member.ALL))))
                .unionRole("U1", "N", "A").unionRole("U2", "N", "B").build(), store -> store
                .fact("Sales").at("H", "a").value("Sold", 1).add()
                .fact("Sales").at("H", "b").value("Sold", 2).add()
                .fact("Sales").at("H", "c").value("Sold", 4).add())) {
            String mdx = "SELECT {[Measures].[Sold]} ON 0, NON EMPTY [H].[H].[H].Members ON 1 FROM [Sales]";
            assertThatMdx(world.run(mdx, "U1")).rows().hasNames("a");
            assertThatMdx(world.run(mdx, "U2")).rows().hasNames("b");
            assertThatMdx(world.run(mdx, "U1")).rows().hasNames("a");
        }
    }

    /** A union of many roles, each opening one leaf per hierarchy, reads without error what a few read. */
    @Test
    void aUnionOfManyRolesReadsWhatAFewRead() {
        for (int n : new int[] { 5, 6, 300 }) {
            CatalogBuilder b = Olap.catalog("Shop").cube("Sales", c -> c
                    .dimension("X", d -> d.hierarchy(h -> h.allMember("All X").level("Group").level("Leaf")))
                    .dimension("Y", d -> d.hierarchy(h -> h.allMember("All Y").level("Group").level("Leaf")))
                    .dimension("Z", d -> d.hierarchy(h -> h.allMember("All Z").level("Group").level("Leaf")))
                    .measure("Sold"));
            String[] names = new String[n];
            for (int i = 0; i < n; i++) {
                names[i] = "R" + i;
                b.role(names[i], r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> {
                    for (String h : new String[] { "X", "Y", "Z" }) {
                        g.hierarchy("[" + h + "].[" + h + "]", Access.Hierarchy.CUSTOM, a -> a.rollup(Access.Rollup.PARTIAL)
                                .member("[" + h + "].[" + h + "].[g1].[l1]", Access.Member.ALL));
                    }
                }));
            }
            b.unionRole("Many", names);
            try (World world = World.of(b.build(), store -> {
                for (String x : new String[] { "l1", "l2" }) {
                    for (String y : new String[] { "l1", "l2" }) {
                        for (String z : new String[] { "l1", "l2" }) {
                            store.fact("Sales").at("X", "g1", x).at("Y", "g1", y).at("Z", "g1", z).value("Sold", 1).add();
                        }
                    }
                }
            })) {
                assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0 FROM [Sales]", "Many")).cell(on("Measures", "Sold")).hasValue(1);
            }
        }
    }
}
