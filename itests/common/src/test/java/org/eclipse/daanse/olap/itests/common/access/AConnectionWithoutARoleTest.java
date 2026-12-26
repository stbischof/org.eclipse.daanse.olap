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
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A connection that names no role.
 *
 * <pre>
 * Geo: one dimension, hierarchies A and B over m1 = 10, m2 = 20, m3 = 30
 * role Narrow: A custom with m1 only, rolled up in part; B hidden
 * </pre>
 *
 * Where the catalog names a default role, a connection without a role is that role: the same axes, the
 * same refusals, the same cells -- ten at the top, not sixty. Where the catalog names none, the connection
 * still has a role, the root, which sees everything a catalog without any role would show.
 */
class AConnectionWithoutARoleTest {

    private static CatalogDef catalog(boolean withDefault) {
        var builder = Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Geo", d -> d
                                .hierarchy("A", h -> h.allMember("All A").level("Place"))
                                .hierarchy("B", h -> h.allMember("All B").level("Place")))
                        .measure("Sold"))
                .role("Narrow", r -> r.catalog(Access.Catalog.CUSTOM)
                        .cube("Sales", Access.Cube.ALL, g -> g
                                .hierarchy("[Geo].[A]", Access.Hierarchy.CUSTOM, h -> h
                                        .rollup(Access.Rollup.PARTIAL).member("[Geo].[A].[m1]", Access.Member.ALL))
                                .hierarchy("[Geo].[B]", Access.Hierarchy.NONE)));
        return (withDefault ? builder.defaultRole("Narrow") : builder).build();
    }

    private static World world(boolean withDefault) {
        return World.of(catalog(withDefault), store -> store
                .fact("Sales").at("Geo", "m1").value("Sold", 10).add()
                .fact("Sales").at("Geo", "m2").value("Sold", 20).add()
                .fact("Sales").at("Geo", "m3").value("Sold", 30).add());
    }

    private static final String TOP = "SELECT {[Measures].[Sold]} ON 0 FROM [Sales]";
    private static final String PLACES = "SELECT {[Measures].[Sold]} ON 0, [Geo].[A].[Place].Members ON 1 FROM [Sales]";

    /** Without a role, the connection reads what the default role reads: ten at the top, one place. */
    @Test
    void withoutARoleItReadsWhatTheDefaultRoleReads() {
        try (World world = world(true)) {
            assertThatMdx(world.run(TOP)).cell(on("Measures", "Sold")).hasValue(10);
            assertThatMdx(world.run(TOP, "Narrow")).cell(on("Measures", "Sold")).hasValue(10);
            assertThatMdx(world.run(PLACES)).rows().hasNames("m1");
            assertThatMdx(world.run(PLACES, "Narrow")).rows().hasNames("m1");
        }
    }

    /** Naming a place the default role hides is refused the same way with and without the role. */
    @Test
    void namingAHiddenPlaceIsRefusedTheSameWay() {
        try (World world = world(true)) {
            String mdx = "SELECT {[Measures].[Sold]} ON 0, {[Geo].[A].[m2]} ON 1 FROM [Sales]";
            MdxAssert.that(world, mdx).fails().withMessageContaining("[m2]");
            MdxAssert.that(world.connection("Narrow"), mdx).fails().withMessageContaining("[m2]");
        }
    }

    /** The hidden hierarchy is absent from the reader without a role as with the role. */
    @Test
    void theHiddenHierarchyIsAbsentEitherWay() {
        try (World world = world(true)) {
            String mdx = "SELECT {[Measures].[Sold]} ON 0, {[Geo].[B].[All B]} ON 1 FROM [Sales]";
            MdxAssert.that(world, mdx).fails();
            MdxAssert.that(world.connection("Narrow"), mdx).fails();
        }
    }

    /** The same catalog without a default role shows everything to a connection without a role. */
    @Test
    void withoutADefaultRoleEverythingIsShown() {
        try (World world = world(false)) {
            assertThatMdx(world.run(TOP)).cell(on("Measures", "Sold")).hasValue(60);
            assertThatMdx(world.run(PLACES)).rows().hasNames("m1", "m2", "m3");
            assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, {[Geo].[B].[All B]} ON 1 FROM [Sales]"))
                    .cell(on("Geo", "All B"), on("Measures", "Sold")).hasValue(60);
        }
    }
}
