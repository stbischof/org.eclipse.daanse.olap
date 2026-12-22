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
package org.eclipse.daanse.olap.itests.common.autoexists;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.provider.store.MemoryStore;
import org.junit.jupiter.api.Test;

/**
 * A role that restricts one hierarchy of a dimension restricts its sisters through the rows they share, as an
 * attribute permission of Analysis Services restricts the other attributes of its dimension (the attribute's members
 * the role may not see take with them the members of the related attributes): a subcategory or a colour the role sees
 * stands in a row with a category it sees. A hierarchy the role restricts itself keeps its own grant and loses what
 * stands with nothing seen.
 *
 * <pre>
 * Product: Category Boats, Garden;  Subcategory Sail, Motor (Boats), Rakes, Spades (Garden)
 *          Assortment Category > Subcategory;  Color Black (Sail, Rakes, Spades), Silver (Sail, Motor)
 * Sales: Boats/Sail/Black 10, Boats/Sail/Silver 15, Boats/Motor/Silver 20, Garden/Rakes/Black 3
 * </pre>
 */
class ARoleOnOneHierarchyRestrictsItsSistersThroughTheRowsTest {

    private static final String CATEGORY = "[Product].[Category]";

    private static CatalogDef shop() {
        return Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Product", d -> d
                        .hierarchy("Category", h -> h.allMember("All Categories").level("Category"))
                        .hierarchy("Subcategory", h -> h.allMember("All Subcategories").level("Subcategory"))
                        .hierarchy("Assortment", h -> h.allMember("All Products").level("Category").level("Subcategory"))
                        .hierarchy("Color", h -> h.allMember("All Colors").level("Color")))
                .measure("Amount"))
                // the allowed set of Analysis Services: the categories the role sees
                .role("Garden Only", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy(CATEGORY, Access.Hierarchy.CUSTOM, h -> h.member("[Product].[Category].[Garden]", Access.Member.ALL))
                        .hierarchy("[Product].[Subcategory]", Access.Hierarchy.CUSTOM, h -> h.throughRows(CATEGORY))
                        .hierarchy("[Product].[Assortment]", Access.Hierarchy.CUSTOM, h -> h.throughRows(CATEGORY))
                        .hierarchy("[Product].[Color]", Access.Hierarchy.CUSTOM, h -> h.throughRows(CATEGORY))))
                // the denied set: everything but the categories named
                .role("No Boats", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy(CATEGORY, Access.Hierarchy.CUSTOM, h -> h
                                .member("[Product].[Category].[All Categories]", Access.Member.ALL)
                                .member("[Product].[Category].[Boats]", Access.Member.NONE))
                        .hierarchy("[Product].[Subcategory]", Access.Hierarchy.CUSTOM, h -> h.throughRows(CATEGORY))))
                // visual totals of the category: the totals of a sister add up what the role sees there
                .role("No Boats Visually", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy(CATEGORY, Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL)
                                .member("[Product].[Category].[All Categories]", Access.Member.ALL)
                                .member("[Product].[Category].[Boats]", Access.Member.NONE))
                        .hierarchy("[Product].[Subcategory]", Access.Hierarchy.CUSTOM, h -> h.throughRows(CATEGORY))))
                // a colour grant of its own and the bikes through the rows: what both let through
                .role("Black Boats", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy(CATEGORY, Access.Hierarchy.CUSTOM, h -> h.member("[Product].[Category].[Boats]", Access.Member.ALL))
                        .hierarchy("[Product].[Color]", Access.Hierarchy.CUSTOM, h -> h.member("[Product].[Color].[Black]", Access.Member.ALL))
                        .hierarchy("[Product].[Subcategory]", Access.Hierarchy.CUSTOM, h -> h.throughRows(CATEGORY))
                        .hierarchy("[Product].[Color]", Access.Hierarchy.CUSTOM, h -> h.throughRows(CATEGORY))))
                // and its other half, joined with the first: what one of them lets through
                .role("Boats Only", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy(CATEGORY, Access.Hierarchy.CUSTOM, h -> h.member("[Product].[Category].[Boats]", Access.Member.ALL))
                        .hierarchy("[Product].[Subcategory]", Access.Hierarchy.CUSTOM, h -> h.throughRows(CATEGORY))))
                .unionRole("Boats Or Garden", "Boats Only", "Garden Only")
                .build();
    }

    private static void sale(MemoryStore store, String category, String subcategory, String color, int amount) {
        store.fact("Sales").atHierarchy("Product", "Category", category).atHierarchy("Product", "Subcategory", subcategory)
                .atHierarchy("Product", "Assortment", category, subcategory).atHierarchy("Product", "Color", color)
                .value("Amount", amount).add();
    }

    private static void fill(MemoryStore store) {
        sale(store, "Boats", "Sail", "Black", 10);
        sale(store, "Boats", "Sail", "Silver", 15);
        sale(store, "Boats", "Motor", "Silver", 20);
        sale(store, "Garden", "Rakes", "Black", 3);
        store.members("Product", "Subcategory").add("Spades");
        store.members("Product", "Assortment").add("Garden", "Spades");
        store.rows("Product")
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Sail").at("Assortment", "Boats", "Sail").at("Color", "Black"))
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Sail").at("Assortment", "Boats", "Sail").at("Color", "Silver"))
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Motor").at("Assortment", "Boats", "Motor").at("Color", "Silver"))
                .row(r -> r.at("Category", "Garden").at("Subcategory", "Rakes").at("Assortment", "Garden", "Rakes").at("Color", "Black"))
                .row(r -> r.at("Category", "Garden").at("Subcategory", "Spades").at("Assortment", "Garden", "Spades").at("Color", "Black"));
    }

    private static World world() {
        return World.of(shop(), ARoleOnOneHierarchyRestrictsItsSistersThroughTheRowsTest::fill);
    }

    private static final String AMOUNT = "SELECT {[Measures].[Amount]} ON 0, ";

    @Test
    void anAllowedCategoryLetsThroughTheSubcategoriesAndColoursOfItsRows() {
        try (World world = world()) {
            assertThatMdx(world.run(AMOUNT + "[Product].[Subcategory].[Subcategory].Members ON 1 FROM [Sales]", "Garden Only"))
                    .rows().hasNames("Rakes", "Spades");
            assertThatMdx(world.run(AMOUNT + "[Product].[Assortment].[Subcategory].Members ON 1 FROM [Sales]", "Garden Only"))
                    .rows().hasNames("Rakes", "Spades");
            assertThatMdx(world.run(AMOUNT + "[Product].[Color].[Color].Members ON 1 FROM [Sales]", "Garden Only"))
                    .rows().hasNames("Black");
        }
    }

    @Test
    void aDeniedCategoryTakesItsSubcategoriesAway() {
        try (World world = world()) {
            assertThatMdx(world.run(AMOUNT + "[Product].[Subcategory].[Subcategory].Members ON 1 FROM [Sales]", "No Boats"))
                    .rows().hasNames("Rakes", "Spades");
        }
    }

    /**
     * Without visual totals the All member of a sister shows the whole; with visual totals of the category, what the
     * role sees: the category stands at the aggregate of what the role sees in every cell.
     */
    @Test
    void theTotalsOfASisterFollowTheGrantItIsSeenThrough() {
        try (World world = world()) {
            String total = AMOUNT + "{[Product].[Subcategory].[All Subcategories]} ON 1 FROM [Sales]";
            assertThatMdx(world.run(total, "No Boats")).cell(on("Subcategory", "All Subcategories"), on("Measures", "Amount"))
                    .hasNumber(48);
            assertThatMdx(world.run(total, "No Boats Visually"))
                    .cell(on("Subcategory", "All Subcategories"), on("Measures", "Amount")).hasNumber(3);
        }
    }

    /** A union of two roles sees the sisters one of them sees. */
    @Test
    void aUnionSeesTheSistersOneOfItsRolesSees() {
        try (World world = world()) {
            String subcategories = AMOUNT + "[Product].[Subcategory].[Subcategory].Members ON 1 FROM [Sales]";
            assertThatMdx(world.run(subcategories, "Boats Only")).rows().hasNames("Sail", "Motor");
            assertThatMdx(world.run(subcategories, "Boats Or Garden")).rows().hasNames("Sail", "Motor", "Rakes", "Spades");
        }
    }

    /** A colour the role restricts itself keeps its own grant and loses what stands with no category it sees. */
    @Test
    void aSisterWithAGrantOfItsOwnKeepsWhatBothLetThrough() {
        try (World world = world()) {
            assertThatMdx(world.run(AMOUNT + "[Product].[Color].[Color].Members ON 1 FROM [Sales]", "Black Boats"))
                    .rows().hasNames("Black");
            assertThatMdx(world.run(AMOUNT + "[Product].[Subcategory].[Subcategory].Members ON 1 FROM [Sales]", "Black Boats"))
                    .rows().hasNames("Sail", "Motor");
        }
    }
}
