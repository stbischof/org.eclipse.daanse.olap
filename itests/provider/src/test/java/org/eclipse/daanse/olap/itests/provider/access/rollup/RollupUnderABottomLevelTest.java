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
package org.eclipse.daanse.olap.itests.provider.access.rollup;

import static org.eclipse.daanse.olap.testkit.result.Expect.empty;
import static org.eclipse.daanse.olap.testkit.result.Expect.expect;
import static org.eclipse.daanse.olap.testkit.result.Expect.value;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Below the lowest level a role sees, the members stay out of reach, and a city of that level keeps the whole
 * value of its shops in every policy while its ancestors roll up by the policy.
 *
 * <pre>
 * Geo                  Amount
 * All Geo                15
 * └─ DE                  15
 *    └─ North            15
 *       ├─ Hamburg        3     the lowest level the role sees
 *       │  ├─ Pier         1
 *       │  └─ Dock         2
 *       └─ Bremen         12    locked away
 *          ├─ Market       4
 *          └─ Hall         8
 * </pre>
 */
class RollupUnderABottomLevelTest {

    static final String EVERY_MEMBER = "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].Members ON 1 FROM [Sales]";

    static void seesDownToTheCities(RoleBuilder role, Access.Rollup rollup) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                .bottomLevel("[Geo].[City]")
                .rollup(rollup)
                .member("[Geo].[DE]", Access.Member.ALL)
                .member("[Geo].[DE].[North].[Bremen]", Access.Member.NONE)));
    }

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h
                            .level("Country").level("Region").level("City").level("Shop")))
                    .measure("Amount"))
            .role("Full", r -> seesDownToTheCities(r, Access.Rollup.FULL))
            .role("Partial", r -> seesDownToTheCities(r, Access.Rollup.PARTIAL))
            .role("Hidden", r -> seesDownToTheCities(r, Access.Rollup.HIDDEN))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "North", "Hamburg", "Pier").value("Amount", 1).add()
                .fact("Sales").at("Geo", "DE", "North", "Hamburg", "Dock").value("Amount", 2).add()
                .fact("Sales").at("Geo", "DE", "North", "Bremen", "Market").value("Amount", 4).add()
                .fact("Sales").at("Geo", "DE", "North", "Bremen", "Hall").value("Amount", 8).add());
    }

    @Nested
    class WhenTheRoleStopsAtTheCitiesAndLocksOneOfThem {

        @Test
        void theAxisEndsAtTheCitiesAndLeavesTheLockedOneOut() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Partial")).rows()
                        .hasNames("All Geo", "DE", "North", "Hamburg");
            }
        }

        @Test
        void theLockedCityCannotBeNamed() {
            try (World world = shop()) {
                assertThatMdx(world.run("SELECT {[Geo].[DE].[North].[Bremen]} ON 0 FROM [Sales]", "Partial"))
                        .failed().withMessageContaining("Bremen");
            }
        }

        @Test
        void fullKeepsTheWholeValueOnEveryAncestor() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Full")).matches(expect()
                        .at("All Geo", "Amount", value(15))
                        .at("DE", "Amount", value(15))
                        .at("North", "Amount", value(15))
                        .at("Hamburg", "Amount", value(3)));
            }
        }

        @Test
        void partialSumsOnlyTheVisibleCityWhileThatCityKeepsItsShops() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Partial")).matches(expect()
                        .at("All Geo", "Amount", value(3))
                        .at("DE", "Amount", value(3))
                        .at("North", "Amount", value(3))
                        .at("Hamburg", "Amount", value(3)));
            }
        }

        @Test
        void hiddenLeavesTheAncestorsEmptyWhileTheVisibleCityKeepsItsShops() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Hidden")).matches(expect()
                        .at("All Geo", "Amount", empty())
                        .at("DE", "Amount", empty())
                        .at("North", "Amount", empty())
                        .at("Hamburg", "Amount", value(3)));
            }
        }
    }
}
