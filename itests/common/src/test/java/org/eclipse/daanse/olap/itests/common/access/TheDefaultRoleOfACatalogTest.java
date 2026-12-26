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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.findings.FindingException;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * The default role of a catalog: named, changed at run time, listed, and refused when unknown.
 *
 * <pre>
 * H: a = 1, b = 2, c = 4        SeesA: a only       SeesB: b only       default: SeesA
 * </pre>
 */
class TheDefaultRoleOfACatalogTest {

    private static CatalogDef catalog(String defaultRole) {
        var b = Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H"))).measure("Sold"))
                .role("SeesA", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[H].[H]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL).member("[H].[H].[a]", Access.Member.ALL))))
                .role("SeesB", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[H].[H]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL).member("[H].[H].[b]", Access.Member.ALL))));
        return (defaultRole == null ? b : b.defaultRole(defaultRole)).build();
    }

    private static World world(String defaultRole) {
        return World.of(catalog(defaultRole), store -> store
                .fact("Sales").at("H", "a").value("Sold", 1).add()
                .fact("Sales").at("H", "b").value("Sold", 2).add()
                .fact("Sales").at("H", "c").value("Sold", 4).add());
    }

    private static final String TOP = "SELECT {[Measures].[Sold]} ON 0 FROM [Sales]";

    private static double top(Connection c) {
        return ((Number) c.execute(c.parseQuery(TOP)).getCell(new int[] { 0 }).getValue()).doubleValue();
    }

    /** Another role set at run time holds for the next query and every reader made after, until it is put back. */
    @Test
    void anotherRoleSetAtRunTimeHoldsUntilItIsPutBack() {
        try (World world = world("SeesA")) {
            Connection c = world.connection();
            Role byDefault = c.getRole();
            assertThat(top(c)).isEqualTo(1.0);

            c.setRole(world.connection("SeesB").getRole());
            assertThat(top(c)).isEqualTo(2.0);
            assertThat(c.getCatalogReader().getHierarchyRootMembers(world.member("[H].[H].[All H]").getHierarchy()))
                    .extracting(m -> m.getName()).containsExactly("All H");

            c.setRole(byDefault);
            assertThat(top(c)).isEqualTo(1.0);
        }
    }

    /** The context names exactly the roles the catalog declares. */
    @Test
    void theContextNamesTheRolesTheCatalogDeclares() {
        try (World world = world("SeesA")) {
            assertThat(world.context().getAccessRoles()).containsExactlyInAnyOrder("SeesA", "SeesB");
        }
    }

    /** A default role the catalog does not declare fails the build of the catalog, naming role and path. */
    @Test
    void aDefaultRoleTheCatalogDoesNotDeclareFailsTheBuild() {
        assertThatThrownBy(() -> catalog("Nobody")).isInstanceOf(FindingException.class)
                .hasMessageContaining("Nobody").hasMessageContaining("Shop");
    }

    /** Without a default role the connection has a role all the same, the root, which sees everything. */
    @Test
    void withoutADefaultRoleTheRootRoleSeesEverything() {
        try (World world = world(null)) {
            Connection c = world.connection();
            assertThat(c.getRole()).isNotNull();
            assertThat(top(c)).isEqualTo(7.0);
            assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, [H].[H].[H].Members ON 1 FROM [Sales]")).rows().hasNames("a", "b", "c");
            assertThat(c.getRole().canAccess(world.member("[H].[H].[c]"))).isTrue();
        }
    }

    /** A default role named in another case finds the role, as the check of duplicate names does. */
    @Test
    void aDefaultRoleNamedInAnotherCaseFindsTheRole() {
        try (World world = world("seesa")) {
            assertThat(top(world.connection())).as("SeesA sees a only").isEqualTo(1.0);
        }
    }
}
