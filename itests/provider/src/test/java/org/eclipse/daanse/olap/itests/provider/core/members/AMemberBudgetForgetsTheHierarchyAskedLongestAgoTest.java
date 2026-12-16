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
package org.eclipse.daanse.olap.itests.provider.core.members;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.util.MemoryWatch;
import org.junit.jupiter.api.Test;

/**
 * The members the loaders of one catalog hold are bounded ({@code memberListCacheMaxWeight}): when a query has
 * ended and they pass the limit, the hierarchy asked for longest ago is forgotten and read again when next asked
 * for; the other stays. A member a result held is {@code equals} to the one read again -- the contract of a member
 * flush. Under memory pressure every idle hierarchy is forgotten.
 *
 * <pre>
 *  Geo      DE: Berlin, Jena, Kiel    FR: Paris, Lyon, Nice      8 members
 *  Product  Food: Tea, Rice, Salt     Tools: Saw, Nail, Rope     8 members
 *  budget 10: Geo and Product together (16) do not fit, one does
 * </pre>
 */
class AMemberBudgetForgetsTheHierarchyAskedLongestAgoTest {

    private static final String CITIES = "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]";
    private static final String ITEMS = "SELECT {[Measures].[Amount]} ON 0, [Product].[Product].[Item].Members ON 1 FROM [Sales]";

    private static World world(int budget) {
        CatalogDef catalog = Olap.catalog("Budget")
                .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                .dimension("Product", d -> d.hierarchy(h -> h.level("Group").level("Item")))
                .cube("Sales", c -> c.dimension("Geo").dimension("Product").measure("Amount"))
                .build();
        return World.of(catalog, store -> {
            store.members("Geo").add("DE", "Berlin").add("DE", "Jena").add("DE", "Kiel")
                    .add("FR", "Paris").add("FR", "Lyon").add("FR", "Nice");
            store.members("Product").add("Food", "Tea").add("Food", "Rice").add("Food", "Salt")
                    .add("Tools", "Saw").add("Tools", "Nail").add("Tools", "Rope");
            store.fact("Sales").at("Geo", "Berlin").at("Product", "Tea").value("Amount", 1).add();
        }).config("memberListCacheMaxWeight", budget).tracing();
    }

    @Test
    void theHierarchyAskedLongestAgoIsReadAgainTheOtherStays() {
        try (World world = world(10)) {
            world.run(CITIES);
            Member jena = world.member("[Geo].[Geo].[DE].[Jena]");
            world.run(ITEMS);
            int afterBoth = world.memberTrace().calls().size();

            world.run(ITEMS);
            assertThat(world.memberTrace().callsSince(afterBoth)).as("Product, asked last, stays")
                    .isEmpty();

            assertThatMdx(world.run(CITIES)).rows().hasNames("Berlin", "Jena", "Kiel", "Paris", "Lyon", "Nice");
            assertThat(world.memberTrace().callsSince(afterBoth)).as("Geo, asked longest ago, is read again")
                    .isNotEmpty();
            Member jenaAgain = world.member("[Geo].[Geo].[DE].[Jena]");
            assertThat(jenaAgain).isNotSameAs(jena).isEqualTo(jena);
            assertThat(jena.getName()).as("a member a result held stays usable").isEqualTo("Jena");
        }
    }

    @Test
    void withinTheLimitNothingIsForgotten() {
        try (World world = world(100)) {
            world.run(CITIES);
            world.run(ITEMS);
            int afterBoth = world.memberTrace().calls().size();
            world.run(CITIES);
            world.run(ITEMS);
            assertThat(world.memberTrace().callsSince(afterBoth)).isEmpty();
        }
    }

    @Test
    void underMemoryPressureEveryIdleHierarchyIsForgotten() {
        try (World world = world(100)) {
            world.run(CITIES);
            world.run(ITEMS);
            int afterBoth = world.memberTrace().calls().size();
            MemoryWatch.relieve();
            world.run(ITEMS);
            assertThat(world.memberTrace().callsSince(afterBoth)).as("read again after the relief").isNotEmpty();
        }
    }
}
