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
 * Above a member a role locks away, FULL shows the whole value, PARTIAL the sum of what stays visible and
 * HIDDEN nothing, however deep below the granted member the locked one sits.
 *
 * <pre>
 * Geo                  Amount
 * All Geo                15
 * └─ DE                  15     granted to every role
 *    ├─ North             3
 *    │  ├─ Hamburg        1
 *    │  │  └─ Pier        1
 *    │  └─ Bremen         2
 *    │     └─ Market      2
 *    └─ South            12
 *       ├─ Munich         4
 *       │  └─ Park        4
 *       └─ Stuttgart      8
 *          └─ Hill        8
 * </pre>
 */
class RollupPolicyByDistanceTest {

    static final String EVERY_MEMBER = "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].Members ON 1 FROM [Sales]";

    static void seesGermanyWithout(RoleBuilder role, String locked, Access.Rollup rollup) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                .rollup(rollup)
                .member("[Geo].[DE]", Access.Member.ALL)
                .member(locked, Access.Member.NONE)));
    }

    static CatalogDef locking(String locked) {
        return Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Geo", d -> d.hierarchy(h -> h
                                .level("Country").level("Region").level("City").level("Shop")))
                        .measure("Amount"))
                .role("Full", r -> seesGermanyWithout(r, locked, Access.Rollup.FULL))
                .role("Partial", r -> seesGermanyWithout(r, locked, Access.Rollup.PARTIAL))
                .role("Hidden", r -> seesGermanyWithout(r, locked, Access.Rollup.HIDDEN))
                .build();
    }

    static World shopLocking(String locked) {
        return World.of(locking(locked), store -> store
                .fact("Sales").at("Geo", "DE", "North", "Hamburg", "Pier").value("Amount", 1).add()
                .fact("Sales").at("Geo", "DE", "North", "Bremen", "Market").value("Amount", 2).add()
                .fact("Sales").at("Geo", "DE", "South", "Munich", "Park").value("Amount", 4).add()
                .fact("Sales").at("Geo", "DE", "South", "Stuttgart", "Hill").value("Amount", 8).add());
    }

    @Nested
    class WhenTheLockedMemberSitsOneLevelBelowTheGrantedOne {

        static World shop() {
            return shopLocking("[Geo].[DE].[North]");
        }

        @Test
        void theLockedRegionIsOnNoAxis() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Partial")).rows()
                        .hasNames("All Geo", "DE", "South", "Munich", "Park", "Stuttgart", "Hill");
            }
        }

        @Test
        void fullKeepsTheWholeValueOnEveryAncestor() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Full")).matches(expect()
                        .at("All Geo", "Amount", value(15))
                        .at("DE", "Amount", value(15))
                        .at("South", "Amount", value(12)));
            }
        }

        @Test
        void partialSumsOnlyWhatStaysVisible() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Partial")).matches(expect()
                        .at("All Geo", "Amount", value(12))
                        .at("DE", "Amount", value(12))
                        .at("South", "Amount", value(12)));
            }
        }

        @Test
        void hiddenLeavesEveryAncestorEmpty() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Hidden")).matches(expect()
                        .at("All Geo", "Amount", empty())
                        .at("DE", "Amount", empty())
                        .at("South", "Amount", value(12)));
            }
        }
    }

    @Nested
    class WhenTheLockedMemberSitsTwoLevelsBelowTheGrantedOne {

        static World shop() {
            return shopLocking("[Geo].[DE].[North].[Hamburg]");
        }

        @Test
        void fullKeepsTheWholeValueOnEveryAncestor() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Full")).matches(expect()
                        .at("All Geo", "Amount", value(15))
                        .at("DE", "Amount", value(15))
                        .at("North", "Amount", value(3)));
            }
        }

        @Test
        void partialSumsOnlyWhatStaysVisibleAllTheWayUp() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Partial")).matches(expect()
                        .at("All Geo", "Amount", value(14))
                        .at("DE", "Amount", value(14))
                        .at("North", "Amount", value(2))
                        .at("Bremen", "Amount", value(2)));
            }
        }

        @Test
        void hiddenLeavesEveryAncestorEmptyAndLeavesTheOthersAlone() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Hidden")).matches(expect()
                        .at("All Geo", "Amount", empty())
                        .at("DE", "Amount", empty())
                        .at("North", "Amount", empty())
                        .at("Bremen", "Amount", value(2))
                        .at("South", "Amount", value(12)));
            }
        }
    }

    @Nested
    class WhenTheLockedMemberSitsThreeLevelsBelowTheGrantedOne {

        static World shop() {
            return shopLocking("[Geo].[DE].[North].[Hamburg].[Pier]");
        }

        @Test
        void fullKeepsTheWholeValueOnEveryAncestor() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Full")).matches(expect()
                        .at("All Geo", "Amount", value(15))
                        .at("DE", "Amount", value(15))
                        .at("North", "Amount", value(3))
                        .at("Hamburg", "Amount", value(1)));
            }
        }

        @Test
        void partialLeavesTheCityWithoutVisibleChildrenEmptyAndSumsTheRest() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Partial")).matches(expect()
                        .at("All Geo", "Amount", value(14))
                        .at("DE", "Amount", value(14))
                        .at("North", "Amount", value(2))
                        .at("Hamburg", "Amount", empty()));
            }
        }

        @Test
        void hiddenLeavesEveryAncestorEmpty() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Hidden")).matches(expect()
                        .at("All Geo", "Amount", empty())
                        .at("DE", "Amount", empty())
                        .at("North", "Amount", empty())
                        .at("Hamburg", "Amount", empty()));
            }
        }
    }
}
