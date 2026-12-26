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

import org.eclipse.daanse.olap.api.access.HierarchyAccess;
import org.eclipse.daanse.olap.api.access.RollupPolicy;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * The details a union of two roles gives for one hierarchy: the widest band of levels (the higher top, the deeper
 * bottom), the more open rollup policy, and inaccessible descendants only where both roles hide some (S6,
 * UnionRoleImpl.UnionHierarchyAccessImpl).
 *
 * <pre>
 * Geo: Country > City;  DE (Berlin, Jena), FR (Paris)
 * Upper: Country level only, rollup HIDDEN          Lower: every level, DE only, rollup PARTIAL
 * </pre>
 */
class TheDetailsOfAUnionOfTwoRolesTest {

    private static World world() {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                        .measure("Amount"))
                .role("Upper", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.HIDDEN)
                                .topLevel("[Geo].[Geo].[Country]").bottomLevel("[Geo].[Geo].[Country]"))))
                .role("Lower", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL)
                                .member("[Geo].[Geo].[DE]", Access.Member.ALL)
                                .member("[Geo].[Geo].[FR]", Access.Member.NONE))))
                .build(), store -> store.fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 1).add()
                        .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 2).add()
                        .fact("Sales").at("Geo", "FR", "Paris").value("Amount", 4).add());
    }

    @Test
    void theUnionGivesTheWidestBandTheMoreOpenPolicyAndHidesOnlyWhatBothHide() {
        try (World world = world()) {
            var both = world.connection("Upper", "Lower");
            Hierarchy geo = world.member("[Geo].[Geo].[DE]").getHierarchy();
            HierarchyAccess union = both.getRole().getAccessDetails(geo);
            HierarchyAccess upper = world.connection("Upper").getRole().getAccessDetails(geo);
            HierarchyAccess lower = world.connection("Lower").getRole().getAccessDetails(geo);
            assertThat(union.getTopLevelDepth()).isEqualTo(Math.min(upper.getTopLevelDepth(), lower.getTopLevelDepth()));
            assertThat(union.getBottomLevelDepth()).isEqualTo(Math.max(upper.getBottomLevelDepth(), lower.getBottomLevelDepth()));
            assertThat(union.getRollupPolicy()).isEqualTo(RollupPolicy.PARTIAL);
            Member de = world.member("[Geo].[Geo].[DE]");
            Member all = world.member("[Geo].[Geo].[All Geo]");
            // a member hides descendants in the union only where both roles hide some below it
            assertThat(union.hasInaccessibleDescendants(de)).isEqualTo(
                    upper.hasInaccessibleDescendants(de) && lower.hasInaccessibleDescendants(de));
            assertThat(lower.hasInaccessibleDescendants(all)).as("Lower hides France").isTrue();
            // the All member lies above Upper's band, so only Lower speaks for it: France stays hidden below it
            assertThat(union.hasInaccessibleDescendants(all)).isTrue();
            assertThat(List.of(union.getAccess(de), union.getAccess(world.member("[Geo].[Geo].[FR]")))).doesNotContainNull();
        }
    }

    /**
     * Lower sees the hierarchy from its root, so the union does too: the All member stays, as a union sees at
     * least what each of its roles sees, not only the higher top of Upper.
     */
    @Test
    void aRoleThatSeesFromTheRootKeepsTheRootInTheUnion() {
        try (World world = world()) {
            var all = "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[All Geo]} ON 1 FROM [Sales]";
            assertThat(world.run(all, "Lower").view()).as("Lower alone sees the All member").isPresent();
            var union = world.run(all, "Upper", "Lower");
            assertThat(union.view()).as(union.describeFailure()).isPresent();
            // the levels the union lists start at the All level, as Lower's do
            var geo = world.member("[Geo].[Geo].[DE]").getHierarchy();
            assertThat(world.connection("Upper", "Lower").getCatalogReader().getHierarchyLevels(geo))
                    .extracting(Level::getName).first().isEqualTo("(All)");
        }
    }
}
