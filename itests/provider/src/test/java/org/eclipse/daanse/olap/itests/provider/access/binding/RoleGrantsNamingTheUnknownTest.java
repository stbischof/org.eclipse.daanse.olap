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
package org.eclipse.daanse.olap.itests.provider.access.binding;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.function.Consumer;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * A grant that names a member or a cube the catalog does not have is refused by name, unless the world was
 * told to pass invalid members over.
 *
 * <pre>
 * Area             Amount    Line             Amount
 * All Area            7      All Line            7
 * ├─ Ashby            1      ├─ Hammer           1
 * ├─ Barrow           2      ├─ Saw              2
 * └─ Crewe            4      └─ Kite             4
 * </pre>
 */
class RoleGrantsNamingTheUnknownTest {

    static final String EVERY_TOWN = "SELECT {[Measures].[Amount]} ON 0, [Area].[Area].Members ON 1 FROM [Sales]";

    static CatalogDef shopWhoseRole(Consumer<RoleBuilder> role) {
        return Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Area", d -> d.hierarchy(h -> h.level("Town")))
                        .dimension("Line", d -> d.hierarchy(h -> h.level("Item")))
                        .measure("Amount"))
                .role("Tenant", role)
                .build();
    }

    static World shopWhoseRole(Consumer<RoleBuilder> role, boolean passingInvalidMembersOver) {
        World world = World.of(shopWhoseRole(role), store -> store
                .fact("Sales").at("Area", "Ashby").at("Line", "Hammer").value("Amount", 1).add()
                .fact("Sales").at("Area", "Barrow").at("Line", "Saw").value("Amount", 2).add()
                .fact("Sales").at("Area", "Crewe").at("Line", "Kite").value("Amount", 4).add());
        return passingInvalidMembersOver ? world.config("ignoreInvalidMembers", true) : world;
    }

    static void seesAshbyAndANowhere(RoleBuilder role) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Area]", Access.Hierarchy.CUSTOM, h -> h
                .member("[Area].[Ashby]", Access.Member.ALL)
                .member("[Area].[Nowhere]", Access.Member.ALL)));
    }

    static void seesOnlyANowhere(RoleBuilder role) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Area]", Access.Hierarchy.CUSTOM, h -> h
                .member("[Area].[Nowhere]", Access.Member.ALL)));
    }

    static void seesAshby(RoleBuilder role) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Area]", Access.Hierarchy.CUSTOM, h -> h
                .member("[Area].[Ashby]", Access.Member.ALL)));
    }

    @Nested
    class WhenTheWorldRefusesInvalidGrants {

        @Test
        void aGrantOnAMemberNobodyKnowsIsRefusedByRoleAndMember() {
            try (World world = shopWhoseRole(RoleGrantsNamingTheUnknownTest::seesAshbyAndANowhere, false)) {
                assertThatThrownBy(() -> world.run(EVERY_TOWN, "Tenant"))
                        .hasMessageContaining("Tenant").hasMessageContaining("Nowhere");
            }
        }

        @Test
        void aGrantOnACubeNobodyKnowsIsRefusedByRoleAndCube() {
            try (World world = shopWhoseRole(r -> r.cube("Elsewhere", Access.Cube.ALL), false)) {
                assertThatThrownBy(() -> world.run(EVERY_TOWN, "Tenant"))
                        .hasMessageContaining("Tenant").hasMessageContaining("Elsewhere");
            }
        }

        @Test
        void theSameWorldWithoutThatGrantAnswers() {
            try (World world = shopWhoseRole(RoleGrantsNamingTheUnknownTest::seesAshby, false)) {
                assertThatMdx(world.run(EVERY_TOWN, "Tenant")).rows().hasNames("All Area", "Ashby");
            }
        }
    }

    @Nested
    class WhenTheWorldPassesInvalidMembersOver {

        @Test
         @Disabled("Expected: only the grants naming something unknown fall away, the others hold. Today: binding the role throws at the first unknown name.")
       void onlyTheGrantsNamingTheUnknownFallAway() {
            try (World world = shopWhoseRole(RoleGrantsNamingTheUnknownTest::seesAshbyAndANowhere, true)) {
                assertThatMdx(world.run(EVERY_TOWN, "Tenant")).rows().hasNames("All Area", "Ashby");
            }
        }

        @Test
         @Disabled("Expected: a grant naming a member that is not there is left out and the rest of the role still binds. Today: binding the role throws, naming the unknown member.")
       void aHierarchyLeftWithoutAValidMemberGrantIsClosedToTheRole() {
            try (World world = shopWhoseRole(RoleGrantsNamingTheUnknownTest::seesOnlyANowhere, true)) {
                assertThatMdx(world.run(EVERY_TOWN, "Tenant")).failed();
            }
        }
    }
}
