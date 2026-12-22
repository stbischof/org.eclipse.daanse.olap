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
 *   SmartCity Jena - initial
 */
package org.eclipse.daanse.olap.itests.function.existence;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * EXISTING and Exists over two hierarchies of one dimension keep the members that stand in rows with the context
 * member of the other hierarchy, as Analysis Services answers. The rows here are
 * the facts -- the provider's fallback where a member source names no rows of the dimension.
 *
 * <pre>
 * Product: Category Boats, Garden;  Subcategory Sail, Motor (Boats), Rakes (Garden), Spades (no fact)
 * Sales: Boats/Sail 10, Boats/Motor 20, Garden/Rakes 3
 * </pre>
 */
class ExistingOverHierarchiesOfOneDimensionTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Product", d -> d
                        .hierarchy("Category", h -> h.allMember("All Categories").level("Category"))
                        .hierarchy("Subcategory", h -> h.allMember("All Subcategories").level("Subcategory")))
                .measure("Amount")).build(), store -> {
                    store.fact("Sales").atHierarchy("Product", "Category", "Boats").atHierarchy("Product", "Subcategory", "Sail").value("Amount", 10).add()
                            .fact("Sales").atHierarchy("Product", "Category", "Boats").atHierarchy("Product", "Subcategory", "Motor").value("Amount", 20).add()
                            .fact("Sales").atHierarchy("Product", "Category", "Garden").atHierarchy("Product", "Subcategory", "Rakes").value("Amount", 3).add();
                    store.members("Product", "Subcategory").add("Spades");
                });
    }

    private static final String COUNTS = "WITH MEMBER [Measures].[N] AS 'Count(EXISTING [Product].[Subcategory].[Subcategory].Members)' "
            + "MEMBER [Measures].[All] AS 'Count([Product].[Subcategory].[Subcategory].Members)' ";

    @Test
    void existingKeepsTheSubcategoriesThatShareRowsWithTheCategoryInTheSlicer() {
        try (World world = world()) {
            var run = world.run(COUNTS + "SELECT {[Measures].[N], [Measures].[All]} ON 0 FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(run).cell(on("Measures", "N")).hasNumber(2);
            // without EXISTING the set stays whole
            assertThatMdx(run).cell(on("Measures", "All")).hasNumber(4);
        }
    }

    @Test
    void existingFollowsTheCategoryOnTheRows() {
        try (World world = world()) {
            var run = world.run(COUNTS + "SELECT {[Measures].[N]} ON 0, [Product].[Category].[Category].Members ON 1 FROM [Sales]");
            assertThatMdx(run).cell(on("Category", "Boats"), on("Measures", "N")).hasNumber(2);
            assertThatMdx(run).cell(on("Category", "Garden"), on("Measures", "N")).hasNumber(1);
        }
    }

    @Test
    void existsKeepsTheSubcategoriesThatShareRowsWithTheGivenCategory() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, Exists([Product].[Subcategory].[Subcategory].Members,"
                    + " {[Product].[Category].[Garden]}) ON 1 FROM [Sales]");
            assertThatMdx(run).rows().hasNames("Rakes");
        }
    }

    /**
     * The axis itself is narrowed as well (auto-exists, as in Analysis Services): the subcategories under
     * Boats alone.
     */
    @Test
    void theAxisUnderTheCategoryShowsTheSubcategoriesThatShareRowsWithIt() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, [Product].[Subcategory].[Subcategory].Members ON 1"
                    + " FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(run).rows().hasNames("Sail", "Motor");
        }
    }

    /** In a cube drawing on others, the cubes it draws on that know the dimension give the rows. */
    @Test
    void inACubeDrawingOnOthersTheCubesItDrawsOnGiveTheRows() {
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
                    store.fact("Sales").atHierarchy("Product", "Category", "Boats").atHierarchy("Product", "Subcategory", "Motor").value("Amount", 20).add()
                            .fact("Sales").atHierarchy("Product", "Category", "Garden").atHierarchy("Product", "Subcategory", "Rakes").value("Amount", 3).add()
                            .fact("Stock").at("Store", "S1").value("OnHand", 5).add();
                })) {
            var run = world.run(COUNTS + "SELECT {[Measures].[N]} ON 0 FROM [Both] WHERE [Product].[Category].[Boats]");
            assertThatMdx(run).cell(on("Measures", "N")).hasNumber(1);
        }
    }
}
