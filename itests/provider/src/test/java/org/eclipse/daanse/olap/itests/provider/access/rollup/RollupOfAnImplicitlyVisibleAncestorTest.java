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
 * A member the role never named is visible because one of its descendants is granted, and it rolls up by the
 * policy while a fully granted sibling keeps its own value in every policy.
 *
 * <pre>
 * Geo                   Amount
 * All Geo                 63
 * └─ DE                   63
 *    ├─ North              3    granted whole
 *    │  ├─ Hamburg         1
 *    │  └─ Bremen          2
 *    ├─ South             12    visible only through Munich
 *    │  ├─ Munich          4    granted
 *    │  └─ Stuttgart       8
 *    └─ East              48    never granted
 *       ├─ Dresden        16
 *       └─ Leipzig        32
 * </pre>
 */
class RollupOfAnImplicitlyVisibleAncestorTest {

    static final String EVERY_MEMBER = "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].Members ON 1 FROM [Sales]";

    static void seesNorthAndMunich(RoleBuilder role, Access.Rollup rollup) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                .rollup(rollup)
                .member("[Geo].[DE].[North]", Access.Member.ALL)
                .member("[Geo].[DE].[South].[Munich]", Access.Member.ALL)));
    }

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("Region").level("City")))
                    .measure("Amount"))
            .role("Full", r -> seesNorthAndMunich(r, Access.Rollup.FULL))
            .role("Partial", r -> seesNorthAndMunich(r, Access.Rollup.PARTIAL))
            .role("Hidden", r -> seesNorthAndMunich(r, Access.Rollup.HIDDEN))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "North", "Hamburg").value("Amount", 1).add()
                .fact("Sales").at("Geo", "DE", "North", "Bremen").value("Amount", 2).add()
                .fact("Sales").at("Geo", "DE", "South", "Munich").value("Amount", 4).add()
                .fact("Sales").at("Geo", "DE", "South", "Stuttgart").value("Amount", 8).add()
                .fact("Sales").at("Geo", "DE", "East", "Dresden").value("Amount", 16).add()
                .fact("Sales").at("Geo", "DE", "East", "Leipzig").value("Amount", 32).add());
    }

    @Nested
    class WhenOneRegionIsGrantedWholeAndAnotherOnlyThroughOneOfItsCities {

        @Test
        void onlyTheGrantedAndTheImplicitlyVisibleMembersAreOnTheAxis() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Partial")).rows()
                        .hasNames("All Geo", "DE", "North", "Hamburg", "Bremen", "South", "Munich");
            }
        }

        @Test
        void theChildrenOfTheCountryAreTheGrantedAndTheImplicitlyVisibleOne() {
            try (World world = shop()) {
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[DE].Children ON 1 FROM [Sales]",
                        "Partial")).rows().hasNames("North", "South");
            }
        }

        @Test
        void fullKeepsTheWholeValueOnTheImplicitlyVisibleMembers() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Full")).matches(expect()
                        .at("All Geo", "Amount", value(63))
                        .at("DE", "Amount", value(63))
                        .at("South", "Amount", value(12))
                        .at("North", "Amount", value(3))
                        .at("Munich", "Amount", value(4)));
            }
        }

        @Test
        void partialSumsOnlyTheVisibleDescendants() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Partial")).matches(expect()
                        .at("All Geo", "Amount", value(7))
                        .at("DE", "Amount", value(7))
                        .at("South", "Amount", value(4))
                        .at("North", "Amount", value(3))
                        .at("Munich", "Amount", value(4)));
            }
        }

        @Test
        void hiddenLeavesTheImplicitlyVisibleMembersEmptyAndTheGrantedSiblingAlone() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEMBER, "Hidden")).matches(expect()
                        .at("All Geo", "Amount", empty())
                        .at("DE", "Amount", empty())
                        .at("South", "Amount", empty())
                        .at("North", "Amount", value(3))
                        .at("Munich", "Amount", value(4)));
            }
        }
    }
}
