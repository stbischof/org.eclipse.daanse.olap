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
package org.eclipse.daanse.olap.itests.provider.access.roles;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.api.access.AccessCatalog;
import org.eclipse.daanse.olap.api.access.AccessCube;
import org.eclipse.daanse.olap.api.access.AccessDimension;
import org.eclipse.daanse.olap.api.access.AccessHierarchy;
import org.eclipse.daanse.olap.api.access.AccessMember;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A dimension shared by two cubes inherits the grant of the cube it is asked through: ALL opens it, CUSTOM without a
 * grant of its own does not (Mondrian: custom is not good enough for inherited access), and a virtual cube passes
 * its own grant on.
 *
 * <pre>
 * Geo shared by A and B, Both virtual over A;   role Split: A ALL, B CUSTOM (Amount only), Both ALL
 * </pre>
 */
class ASharedDimensionUnderTwoCubeGrantsTest {

    private static World world() {
        return World.of(Olap.catalog("Shop")
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .cube("A", c -> c.dimension("Geo").measure("Amount"))
                .cube("B", c -> c.dimension("Geo").measure("Units"))
                .virtualCube("Both", v -> v.cube("A").dimension("Geo").measure("A", "Amount"))
                .role("Split", r -> r.catalog(Access.Catalog.CUSTOM).cube("A", Access.Cube.ALL)
                        .cube("B", Access.Cube.CUSTOM, g -> g.hierarchy("[Measures]", Access.Hierarchy.ALL))
                        .cube("Both", Access.Cube.ALL))
                .build(), store -> store.fact("A").at("Geo", "DE").value("Amount", 10).add()
                        .fact("B").at("Geo", "DE").value("Units", 5).add());
    }

    private static List<String> columns(World world, String mdx) {
        var outcome = world.run(mdx, "Split");
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure())).axis(0).orElseThrow()
                .uniqueNames();
    }

    @Test
    void theCubeTheDimensionIsAskedThroughDecides() {
        try (World world = world()) {
            assertThat(columns(world, "SELECT [Geo].[Geo].[Country].Members ON 0 FROM [A]")).containsExactly("[Geo].[Geo].[DE]");
            var inB = world.run("SELECT [Geo].[Geo].[Country].Members ON 0 FROM [B]", "Split");
            assertThat(inB.view()).as("CUSTOM without a grant on Geo hides it in B").isEmpty();
            assertThat(inB.describeFailure()).contains("Geo").doesNotContain("Failed to parse");
            assertThat(columns(world, "SELECT [Geo].[Geo].[Country].Members ON 0 FROM [Both]")).containsExactly("[Geo].[Geo].[DE]");
        }
    }

    /** The role names the exact access of every kind of element, never none at all (S6: RoleImpl.getAccess). */
    @Test
    void theRoleNamesTheAccessOfEveryKindOfElement() {
        try (World world = world()) {
            var role = world.connection("Split").getRole();
            var reader = world.connection().getCatalogReader();
            var cubes = reader.getCubes();
            var a = cubes.stream().filter(c -> c.getName().equals("A")).findFirst().orElseThrow();
            var b = cubes.stream().filter(c -> c.getName().equals("B")).findFirst().orElseThrow();
            assertThat(role.getAccess(a)).isEqualTo(AccessCube.ALL);
            assertThat(role.getAccess(b)).isEqualTo(AccessCube.CUSTOM);
            assertThat(role.getAccess(a.getCatalog())).isEqualTo(AccessCatalog.CUSTOM);
            var geoInB = b.getDimensions().stream().filter(d -> d.getName().equals("Geo")).findFirst().orElseThrow();
            assertThat(role.getAccess(geoInB)).isNotNull();
            var geoInA = a.getDimensions().stream().filter(d -> d.getName().equals("Geo")).findFirst().orElseThrow();
            assertThat(role.getAccess(geoInA)).isEqualTo(AccessDimension.ALL);
            assertThat(role.getAccess(geoInA.getHierarchies().get(0))).isEqualTo(AccessHierarchy.ALL);
            assertThat(role.getAccess(geoInA.getHierarchies().get(0).getLevels().get(1))).isNotNull()
                    .isNotEqualTo(AccessMember.NONE);
        }
    }
}
