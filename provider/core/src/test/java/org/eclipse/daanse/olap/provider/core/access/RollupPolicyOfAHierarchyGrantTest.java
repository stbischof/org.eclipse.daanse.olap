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
package org.eclipse.daanse.olap.provider.core.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.api.access.RollupPolicy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.ElementInfo;
import org.eclipse.daanse.olap.metadata.model.Grants;
import org.eclipse.daanse.olap.metadata.model.RoleDef;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * A hierarchy grant that says nothing about rolling up means the whole value, and a grant that names a policy
 * hands that policy on to the role unchanged.
 *
 * <pre>
 * Geo              Amount
 * All Geo            30
 * └─ DE              30     granted
 *    ├─ Berlin       10
 *    └─ Jena         20     locked away
 * </pre>
 */
class RollupPolicyOfAHierarchyGrantTest {

    static void seesGermanyWithoutJena(RoleBuilder role, Access.Rollup rollup) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> {
            if (rollup != null) {
                h.rollup(rollup);
            }
            h.member("[Geo].[DE]", Access.Member.ALL).member("[Geo].[DE].[Jena]", Access.Member.NONE);
        }));
    }

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount"))
            .role("Unsaid", r -> seesGermanyWithoutJena(r, null))
            .role("Full", r -> seesGermanyWithoutJena(r, Access.Rollup.FULL))
            .role("Partial", r -> seesGermanyWithoutJena(r, Access.Rollup.PARTIAL))
            .role("Hidden", r -> seesGermanyWithoutJena(r, Access.Rollup.HIDDEN))
            .build();

    static final CatalogDef DESCRIBED = new CatalogDef(SHOP.name(), SHOP.sharedDimensions(), SHOP.cubes(), SHOP.namedSets(),
            List.of(new RoleDef("Straight", Access.Catalog.NONE,
                    List.of(new Grants.CubeGrant("Sales", Access.Cube.ALL, List.of(),
                            List.of(new Grants.HierarchyGrant("[Geo]", Access.Hierarchy.CUSTOM, null, null,
                                    Access.Rollup.HIDDEN,
                                    List.of(new Grants.MemberGrant("[Geo].[DE]", Access.Member.ALL)))))),
                    List.of(), ElementInfo.DEFAULT)),
            null, SHOP.parameters(), SHOP.functions(), SHOP.info());

    static ProviderProbe probe(CatalogDef catalog) {
        return ProviderProbe.of(catalog).filledWith(store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add());
    }

    static RollupPolicy policyOf(ProviderProbe probe, String role) {
        Member country = probe.member("Sales", "[Geo].[DE]");
        return probe.connection(role).getRole().getAccessDetails(country.getHierarchy()).getRollupPolicy();
    }

    static Access.Rollup describedPolicyOf(CatalogDef catalog, String role) {
        return catalog.roles().stream().filter(r -> r.name().equals(role)).findFirst().orElseThrow()
                .cubeGrants().getFirst().hierarchies().getFirst().rollup();
    }

    @Nested
    class WhenTheGrantSaysNothingAboutRollingUp {

        @Test
        void theDescriptionCarriesTheWholeValue() {
            assertThat(describedPolicyOf(SHOP, "Unsaid")).isEqualTo(Access.Rollup.FULL);
        }

        @Test
        void theRoleRollsUpToTheWholeValue() {
            try (ProviderProbe probe = probe(SHOP)) {
                assertThat(policyOf(probe, "Unsaid")).isEqualTo(RollupPolicy.FULL);
            }
        }
    }

    @Nested
    class WhenTheGrantNamesAPolicy {

        @Test
        void everyPolicyOfTheBuilderReachesTheRoleUnchanged() {
            try (ProviderProbe probe = probe(SHOP)) {
                assertThat(policyOf(probe, "Full")).isEqualTo(RollupPolicy.FULL);
                assertThat(policyOf(probe, "Partial")).isEqualTo(RollupPolicy.PARTIAL);
                assertThat(policyOf(probe, "Hidden")).isEqualTo(RollupPolicy.HIDDEN);
            }
        }

        @Test
        void aPolicyTheDescriptionItselfNamesReachesTheRoleUnchanged() {
            try (ProviderProbe probe = probe(DESCRIBED)) {
                assertThat(describedPolicyOf(DESCRIBED, "Straight")).isEqualTo(Access.Rollup.HIDDEN);
                assertThat(policyOf(probe, "Straight")).isEqualTo(RollupPolicy.HIDDEN);
            }
        }
    }
}
