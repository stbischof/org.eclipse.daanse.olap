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
 *   SmartCity Jena - initial
 */
package org.eclipse.daanse.olap.itests.provider.access.binding;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;
import java.util.function.Consumer;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.metadata.relational.DatabaseSchemaDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * The rules of the role binder both arts share (RoleBinder), as the relational art held them
 * before: a member grant stands only under a custom hierarchy grant, a granted member lies in the granted hierarchy,
 * and a grant on database tables binds to nothing in an art that reads no tables, leaving the OLAP grants of the
 * role as they are.
 */
class TheSharedRoleBinderTest {

    private static World shop(Consumer<RoleBuilder> role) {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("City")))
                        .dimension("Season", d -> d.hierarchy(h -> h.allMember("All Seasons").level("Season")))
                        .measure("Amount"))
                .role("Clerk", role).build(), store -> store
                        .fact("Sales").at("Geo", "Jena").at("Season", "Summer").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "Erfurt").at("Season", "Winter").value("Amount", 5).add());
    }

    private static void firstQueryOf(World world) {
        var outcome = world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]", "Clerk");
        if (outcome.failure().isPresent()) {
            throw new IllegalStateException(outcome.failure().get());
        }
    }

    @Test
    void aMemberGrantStandsOnlyUnderACustomHierarchyGrant() {
        assertThatThrownBy(() -> {
            try (World world = shop(r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL,
                    c -> c.hierarchy("[Geo].[Geo]", Access.Hierarchy.ALL, h -> h.member("[Geo].[Geo].[Jena]",
                            Access.Member.NONE))))) {
                firstQueryOf(world);
            }
        }).hasStackTraceContaining("which needs custom access to the hierarchy");
    }

    @Test
    void aGrantedMemberLiesInTheGrantedHierarchy() {
        assertThatThrownBy(() -> {
            try (World world = shop(r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL,
                    c -> c.hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h.member(
                            "[Season].[Season].[Summer]", Access.Member.ALL))))) {
                firstQueryOf(world);
            }
        }).hasStackTraceContaining("but the member belongs to");
    }

    @Test
    void aDatabaseGrantBindsToNothingWhereNoTablesAreReadAndTheOlapGrantsHold() {
        DatabaseSchemaDef shop = DatabaseSchemaDef.build("shop", s -> s.table("sales",
                t -> t.column("amount", ValueKind.NUMERIC)));
        try (World world = shop(r -> r.catalog(Access.Catalog.ALL)
                .databaseSchema(shop, Access.Database.NONE, List.of())
                .cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM,
                        h -> h.member("[Geo].[Geo].[Jena]", Access.Member.ALL))))) {
            // the custom grant holds: the role sees Jena only, the total under the default full rollup stays 15
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]",
                    "Clerk")).cell(on("Geo", "Jena"), on("Measures", "Amount")).hasNumber(10);
            assertThatMdx(world.run("WITH MEMBER [Measures].[Cities] AS Count([Geo].[Geo].[City].Members)"
                    + " SELECT {[Measures].[Cities]} ON 0 FROM [Sales]", "Clerk"))
                    .cell(on("Measures", "Cities")).hasNumber(1);
        }
    }
}
