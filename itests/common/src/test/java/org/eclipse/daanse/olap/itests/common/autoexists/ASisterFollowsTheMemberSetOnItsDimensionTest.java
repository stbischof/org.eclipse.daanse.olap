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

import org.eclipse.daanse.olap.common.ConfigConstants;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.provider.store.MemoryStore;
import org.junit.jupiter.api.Test;

/**
 * CurrentMember of a hierarchy left at its default follows the member set on another hierarchy of its dimension, as
 * far as the rows determine it (both public servers alike): under a subcategory
 * the category is its category and the user hierarchy stands at the subcategory (q77a, q77c), under a category the
 * subcategory stays All (q77b), each row of an axis has its own (q77d). A level follows only when it depends on the
 * set level over every row: Rakes has a single colour, yet Color stays All, because Sail has two (q78b, Brakes).
 *
 * <pre>
 * Product: Category Boats, Garden;  Subcategory Sail, Motor (Boats), Rakes, Spades (Garden)
 *          Assortment Category > Subcategory;  Color Black (Sail, Rakes, Spades), Silver (Sail, Motor)
 * Sales: Boats/Sail/Black 10, Boats/Sail/Silver 15, Boats/Motor/Silver 20, Garden/Rakes/Black 3
 * </pre>
 */
class ASisterFollowsTheMemberSetOnItsDimensionTest {

    private static CatalogDef shop() {
        return Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Product", d -> d
                        .hierarchy("Category", h -> h.allMember("All Categories").level("Category"))
                        .hierarchy("Subcategory", h -> h.allMember("All Subcategories").level("Subcategory"))
                        .hierarchy("Assortment", h -> h.allMember("All Products").level("Category").level("Subcategory"))
                        .hierarchy("Color", h -> h.allMember("All Colors").level("Color")))
                .measure("Amount")
                .calculatedMember("Here", "[Product].[Category].CurrentMember.Name || \"/\" || [Product].[Subcategory].CurrentMember.Name"
                        + " || \"/\" || [Product].[Assortment].CurrentMember.Name || \"/\" || [Product].[Color].CurrentMember.Name",
                        m -> m.hierarchy("[Measures]")))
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
        store.rows("Product")
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Sail").at("Assortment", "Boats", "Sail").at("Color", "Black"))
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Sail").at("Assortment", "Boats", "Sail").at("Color", "Silver"))
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Motor").at("Assortment", "Boats", "Motor").at("Color", "Silver"))
                .row(r -> r.at("Category", "Garden").at("Subcategory", "Rakes").at("Assortment", "Garden", "Rakes").at("Color", "Black"))
                .row(r -> r.at("Category", "Garden").at("Subcategory", "Spades").at("Assortment", "Garden", "Spades").at("Color", "Black"));
    }

    private static World world() {
        return World.of(shop(), ASisterFollowsTheMemberSetOnItsDimensionTest::fill);
    }

    private static void here(World world, String where, String expected) {
        var run = world.run("SELECT {[Measures].[Here]} ON 0 FROM [Sales] WHERE " + where);
        assertThatMdx(run).cell(on("Measures", "Here")).hasValue(expected);
    }

    /** q77a: under a subcategory the category is its category, the user hierarchy stands at it, the colour stays All. */
    @Test
    void underASubcategoryTheCategoryAndTheUserHierarchyFollow() {
        try (World world = world()) {
            here(world, "[Product].[Subcategory].[Sail]", "Boats/Sail/Sail/All Colors");
        }
    }

    /** q77b: under a category the subcategory is not determined and stays All; the user hierarchy stands at the category. */
    @Test
    void underACategoryTheSubcategoryStaysAll() {
        try (World world = world()) {
            here(world, "[Product].[Category].[Boats]", "Boats/All Subcategories/Boats/All Colors");
        }
    }

    /** q77c: a member of the user hierarchy sets the attribute hierarchies of its levels. */
    @Test
    void underALeafOfTheUserHierarchyTheAttributeHierarchiesFollow() {
        try (World world = world()) {
            here(world, "[Product].[Assortment].[Boats].[Sail]", "Boats/Sail/Sail/All Colors");
        }
    }

    /** q78b: Rakes has a single colour, but a subcategory does not determine a colour over all rows: Color stays All. */
    @Test
    void aLevelThatDependsForOneMemberOnlyIsNotFollowed() {
        try (World world = world()) {
            here(world, "[Product].[Subcategory].[Rakes]", "Garden/Rakes/Rakes/All Colors");
        }
    }

    /** q77d: on an axis each row has its own category; the colour of the slicer stays. */
    @Test
    void eachRowOfAnAxisHasItsOwnFollowedMembers() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Here]} ON 0, [Product].[Subcategory].[Subcategory].Members ON 1"
                    + " FROM [Sales] WHERE [Product].[Color].[Silver]");
            assertThatMdx(run).rows().hasNames("Sail", "Motor");
            assertThatMdx(run).cell(on("Subcategory", "Sail"), on("Measures", "Here")).hasValue("Boats/Sail/Sail/Silver");
            assertThatMdx(run).cell(on("Subcategory", "Motor"), on("Measures", "Here")).hasValue("Boats/Motor/Motor/Silver");
        }
    }

    /** The cell reads the members set, not the followed ones: the amount under a subcategory is its own. */
    @Test
    void theCellReadsWhatIsSet() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Product].[Subcategory].[Sail]");
            assertThatMdx(run).cell(on("Measures", "Amount")).hasNumber(25);
        }
    }

    /** With the switch off a hierarchy left at its default stays there, as Mondrian answers. */
    @Test
    void withTheSwitchOffNothingFollows() {
        try (World world = world()) {
            world.context().putConfigValue(ConfigConstants.AUTO_EXISTS, false);
            here(world, "[Product].[Subcategory].[Sail]", "All Categories/Sail/All Products/All Colors");
        }
    }
}
