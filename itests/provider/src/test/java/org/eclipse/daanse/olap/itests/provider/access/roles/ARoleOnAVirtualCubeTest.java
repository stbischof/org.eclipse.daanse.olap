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
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A role that restricts a hierarchy on a virtual cube: the restriction holds there and not in the base cube, and
 * the sets built under it (Members, a filter by name, TopCount) hold only what the role sees.
 *
 * <pre>
 * Sales: Geo (All Geo) > Country DE 10, FR 20, IT 40     Both: virtual over Sales
 * role Virtual: Both with Geo DE, FR; Sales whole        role NoBase: Sales none, Both all
 * </pre>
 */
class ARoleOnAVirtualCubeTest {

    private static World world() {
        return World.of(Olap.catalog("Shop")
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .cube("Sales", c -> c.dimension("Geo").measure("Amount"))
                .virtualCube("Both", v -> v.cube("Sales").dimension("Geo").measure("Sales", "Amount"))
                .role("Virtual", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL)
                        .cube("Both", Access.Cube.ALL, g -> g.hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM,
                                h -> h.rollup(Access.Rollup.PARTIAL).member("[Geo].[Geo].[DE]", Access.Member.ALL)
                                        .member("[Geo].[Geo].[FR]", Access.Member.ALL))))
                .role("NoBase", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.NONE, g -> { })
                        .cube("Both", Access.Cube.ALL, g -> { }))
                .build(), store -> store.fact("Sales").at("Geo", "DE").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "FR").value("Amount", 20).add()
                        .fact("Sales").at("Geo", "IT").value("Amount", 40).add());
    }

    private static List<String> columns(World world, String mdx, String role) {
        var outcome = world.run(mdx, role);
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure())).axis(0).orElseThrow()
                .uniqueNames();
    }

    @Test
    void theRestrictionHoldsInTheVirtualCubeAndNotInTheBase() {
        try (World world = world()) {
            assertThat(columns(world, "SELECT [Geo].[Geo].[Country].Members ON 0 FROM [Both]", "Virtual"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]");
            assertThat(columns(world, "SELECT [Geo].[Geo].[Country].Members ON 0 FROM [Sales]", "Virtual"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]", "[Geo].[Geo].[IT]");
            var hidden = world.run("SELECT {[Geo].[Geo].[IT]} ON 0 FROM [Both]", "Virtual");
            assertThat(hidden.view()).as("a member the role hides cannot be named").isEmpty();
            assertThat(hidden.describeFailure()).contains("IT").doesNotContain("Failed to parse");
        }
    }

    @Test
    void validMeasureAnswersAlthoughTheRoleHidesTheBaseCube() {
        try (World world = world()) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[V] AS 'ValidMeasure([Measures].[Amount])'"
                    + " SELECT {[Measures].[V]} ON 0 FROM [Both]", "NoBase")).cell(on("Measures", "V")).hasValue(70);
        }
    }

    @Test
    void aFilterByNameAndTopCountInTheVirtualCubeSeeOnlyVisibleMembers() {
        try (World world = world()) {
            assertThat(columns(world, "SELECT Filter([Geo].[Geo].[Country].Members,"
                    + " [Geo].[Geo].CurrentMember.Name MATCHES \"(DE|IT)\") ON 0 FROM [Both]", "Virtual"))
                    .containsExactly("[Geo].[Geo].[DE]");
            assertThat(columns(world, "SELECT TopCount([Geo].[Geo].[Country].Members, 1, [Measures].[Amount]) ON 0"
                    + " FROM [Both]", "Virtual")).as("the best among the visible, not IT removed afterwards")
                    .containsExactly("[Geo].[Geo].[FR]");
        }
    }
}
