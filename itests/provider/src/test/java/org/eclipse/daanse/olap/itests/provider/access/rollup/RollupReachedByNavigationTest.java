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

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * A member a query reaches by navigation carries the same partial value as one it names outright, and the
 * chain of ancestors holds only what the role may see.
 *
 * <pre>
 * Geo              Amount
 * All Geo            60
 * └─ DE              60
 *    ├─ North        10
 *    ├─ South        20
 *    └─ East         30    locked away from every role
 * </pre>
 */
class RollupReachedByNavigationTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("Region")))
                    .measure("Amount"))
            .role("Partial", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[DE]", Access.Member.ALL)
                            .member("[Geo].[DE].[East]", Access.Member.NONE))))
            .role("Regions", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                            .topLevel("[Geo].[Region]")
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[DE]", Access.Member.ALL)
                            .member("[Geo].[DE].[East]", Access.Member.NONE))))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "North").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "South").value("Amount", 20).add()
                .fact("Sales").at("Geo", "DE", "East").value("Amount", 30).add());
    }

    @Nested
    class WhenTheCountryIsReachedFromOneOfItsVisibleRegions {

        @Test
        void theParentCarriesTheSumOfTheVisibleRegions() {
            try (World world = shop()) {
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " {[Geo].[DE].[North].Parent} ON 1 FROM [Sales]", "Partial")).values(30);
            }
        }

        @Test
       void everyAscendantCarriesTheSumOfTheVisibleRegions() {
            try (World world = shop()) {
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " Ascendants([Geo].[DE].[North]) ON 1 FROM [Sales]", "Partial"))
                        .rows().hasNames("North", "DE", "All Geo");
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " Ascendants([Geo].[DE].[North]) ON 1 FROM [Sales]", "Partial")).values(10, 30, 30);
            }
        }

        @Test
        void hierarchizeAndFirstChildReachTheSameValues() {
            try (World world = shop()) {
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " Hierarchize({[Geo].[DE].[North].Parent, [Geo].[DE].[North].Parent.FirstChild})"
                        + " ON 1 FROM [Sales]", "Partial")).values(30, 10);
            }
        }
    }

    @Nested
    class WhenTheRoleStartsBelowTheTopOfTheHierarchy {

        @Test
       void theAscendantsHoldNothingAboveTheTopLevelOfTheRole() {
            try (World world = shop()) {
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " Ascendants([Geo].[DE].[North]) ON 1 FROM [Sales]", "Regions"))
                        .rows().hasNames("North");
            }
        }
    }
}
