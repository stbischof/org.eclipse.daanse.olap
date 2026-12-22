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
package org.eclipse.daanse.olap.itests.function.existence;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.provider.store.MemoryStore;
import org.junit.jupiter.api.Test;

/**
 * A member source that names the rows of a dimension beside its facts ({@code MemoryStore.rows}) answers EXISTING
 * and Exists over two hierarchies of one dimension from those rows, as Analysis Services reads the dimension table: a
 * subcategory without a single sale still stands with its category. Without declared rows the facts are the rows, and
 * such a subcategory stands with nothing.
 *
 * <pre>
 * Product: Category Boats, Garden;  Subcategory Sail, Motor (Boats), Rakes (Garden), Spades (Garden, no fact)
 * Sales: Boats/Sail 10, Boats/Motor 20, Garden/Rakes 3
 * </pre>
 */
class TheRowsOfADimensionTest {

    private static CatalogDef shop() {
        return Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Product", d -> d
                        .hierarchy("Category", h -> h.allMember("All Categories").level("Category"))
                        .hierarchy("Subcategory", h -> h.allMember("All Subcategories").level("Subcategory")))
                .measure("Amount")).build();
    }

    private static void facts(MemoryStore store) {
        store.fact("Sales").atHierarchy("Product", "Category", "Boats").atHierarchy("Product", "Subcategory", "Sail").value("Amount", 10).add()
                .fact("Sales").atHierarchy("Product", "Category", "Boats").atHierarchy("Product", "Subcategory", "Motor").value("Amount", 20).add()
                .fact("Sales").atHierarchy("Product", "Category", "Garden").atHierarchy("Product", "Subcategory", "Rakes").value("Amount", 3).add();
        store.members("Product", "Subcategory").add("Spades");
    }

    private static void rows(MemoryStore store) {
        store.rows("Product")
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Sail"))
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Motor"))
                .row(r -> r.at("Category", "Garden").at("Subcategory", "Rakes"))
                .row(r -> r.at("Category", "Garden").at("Subcategory", "Spades"));
    }

    private static final String EXISTS = "SELECT {[Measures].[Amount]} ON 0, Exists([Product].[Subcategory].[Subcategory].Members,"
            + " {[Product].[Category].[Garden]}) ON 1 FROM [Sales]";

    @Test
    void withDeclaredRowsASubcategoryWithoutAFactStandsWithItsCategory() {
        try (World world = World.of(shop(), store -> {
            facts(store);
            rows(store);
        })) {
            assertThatMdx(world.run(EXISTS)).rows().hasNames("Rakes", "Spades");
            var counted = world.run("WITH MEMBER [Measures].[N] AS 'Count(EXISTING [Product].[Subcategory].[Subcategory].Members)' "
                    + "SELECT {[Measures].[N]} ON 0 FROM [Sales] WHERE [Product].[Category].[Garden]");
            assertThatMdx(counted).cell(on("Measures", "N")).hasNumber(2);
        }
    }

    /** Without declared rows the facts are the rows: Spades has none and stands with nothing. */
    @Test
    void withoutDeclaredRowsTheFactsAreTheRows() {
        try (World world = World.of(shop(), TheRowsOfADimensionTest::facts)) {
            assertThatMdx(world.run(EXISTS)).rows().hasNames("Rakes");
        }
    }

    /** A row that leaves a hierarchy out carries no member of it: Spades stands with no category then. */
    @Test
    void aRowWithoutTheOtherHierarchyStandsWithNothing() {
        try (World world = World.of(shop(), store -> {
            facts(store);
            store.rows("Product")
                    .row(r -> r.at("Category", "Garden").at("Subcategory", "Rakes"))
                    .row(r -> r.at("Subcategory", "Spades"));
        })) {
            assertThatMdx(world.run(EXISTS)).rows().hasNames("Rakes");
        }
    }

    /** In a cube drawing on others, the rows a dimension declares answer there as well. */
    @Test
    void inACubeDrawingOnOthersTheDeclaredRowsAnswer() {
        try (World world = World.of(Olap.catalog("Shop")
                .dimension("Product", d -> d
                        .hierarchy("Category", h -> h.allMember("All Categories").level("Category"))
                        .hierarchy("Subcategory", h -> h.allMember("All Subcategories").level("Subcategory")))
                .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Stores").level("Store")))
                .cube("Sales", c -> c.dimension("Product").measure("Amount"))
                .cube("Stock", c -> c.dimension("Store").measure("OnHand"))
                .virtualCube("Both", v -> v.cube("Sales").cube("Stock").dimension("Product").dimension("Store")
                        .measure("Sales", "Amount").measure("Stock", "OnHand"))
                .build(), store -> {
                    store.fact("Sales").atHierarchy("Product", "Category", "Garden").atHierarchy("Product", "Subcategory", "Rakes").value("Amount", 3).add()
                            .fact("Stock").at("Store", "S1").value("OnHand", 5).add();
                    store.members("Product", "Subcategory").add("Spades");
                    rows(store);
                })) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, Exists([Product].[Subcategory].[Subcategory].Members,"
                    + " {[Product].[Category].[Garden]}) ON 1 FROM [Both]");
            assertThatMdx(run).rows().hasNames("Rakes", "Spades");
        }
    }
}
