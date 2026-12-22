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
 * Tuple existence in the formula of a cell (both public servers alike): a tuple of
 * members of two hierarchies of one dimension exists only when a row carries them together, in a formula as on an
 * axis -- q68: {@code Count(CrossJoin([Category].Members, [Subcategory].Members))} counts the pairs a row carries, a
 * set of tuples written out keeps the tuples a row carries. The slicer takes no part in a formula: q73 counts both
 * subcategories listed under Boats, only EXISTING narrows them.
 *
 * <pre>
 * Product: Category Boats, Garden;  Subcategory Sail, Motor (Boats), Rakes, Spades (Garden; Spades without a fact)
 *          Color Black (Sail, Rakes, Spades), Silver (Motor)
 * Sales: Boats/Sail/Black 10, Boats/Motor/Silver 20, Garden/Rakes/Black 3
 * </pre>
 */
class ATupleOfSistersInAFormulaStandsInARowTest {

    private static CatalogDef shop() {
        return Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Product", d -> d
                        .hierarchy("Category", h -> h.allMember("All Categories").level("Category"))
                        .hierarchy("Subcategory", h -> h.allMember("All Subcategories").level("Subcategory"))
                        .hierarchy("Color", h -> h.allMember("All Colors").level("Color")))
                .measure("Amount")).build();
    }

    private static void fill(MemoryStore store) {
        store.fact("Sales").atHierarchy("Product", "Category", "Boats").atHierarchy("Product", "Subcategory", "Sail")
                .atHierarchy("Product", "Color", "Black").value("Amount", 10).add()
                .fact("Sales").atHierarchy("Product", "Category", "Boats").atHierarchy("Product", "Subcategory", "Motor")
                .atHierarchy("Product", "Color", "Silver").value("Amount", 20).add()
                .fact("Sales").atHierarchy("Product", "Category", "Garden").atHierarchy("Product", "Subcategory", "Rakes")
                .atHierarchy("Product", "Color", "Black").value("Amount", 3).add();
        store.members("Product", "Subcategory").add("Spades");
        store.rows("Product")
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Sail").at("Color", "Black"))
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Motor").at("Color", "Silver"))
                .row(r -> r.at("Category", "Garden").at("Subcategory", "Rakes").at("Color", "Black"))
                .row(r -> r.at("Category", "Garden").at("Subcategory", "Spades").at("Color", "Black"));
    }

    private static World world() {
        return World.of(shop(), ATupleOfSistersInAFormulaStandsInARowTest::fill);
    }

    private static final String CATEGORIES = "[Product].[Category].[Category].Members";
    private static final String SUBCATEGORIES = "[Product].[Subcategory].[Subcategory].Members";
    private static final String COLORS = "[Product].[Color].[Color].Members";
    private static final String PAIRS = "CrossJoin(" + CATEGORIES + ", " + SUBCATEGORIES + ")";
    private static final String WRITTEN_OUT = "{([Product].[Category].[Boats], [Product].[Subcategory].[Rakes]),"
            + " ([Product].[Category].[Boats], [Product].[Subcategory].[Motor])}";

    /** A formula counting the set holds this many tuples. */
    private static void counts(World world, String set, int tuples) {
        var run = world.run("WITH MEMBER [Measures].[N] AS Count(" + set + ") SELECT {[Measures].[N]} ON 0 FROM [Sales]");
        assertThatMdx(run).cell(on("Measures", "N")).hasNumber(tuples);
    }

    /** q68 C: the crossjoin in a formula holds the four pairs a row carries, not all eight. */
    @Test
    void aCrossJoinInAFormulaCountsThePairsThatShareARow() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[C] AS Count(" + PAIRS + ") SELECT {[Measures].[C]} ON 0 FROM [Sales]");
            assertThatMdx(run).cell(on("Measures", "C")).hasNumber(4);
        }
    }

    /** The same pairs whichever way the crossjoin is written or read: the * operator, a list, a sorted list, three sets. */
    @Test
    void everyFormOfTheCrossJoinHoldsThePairsThatShareARow() {
        try (World world = world()) {
            counts(world, CATEGORIES + " * " + SUBCATEGORIES, 4);
            counts(world, "Head(" + PAIRS + ", 8)", 4);
            counts(world, "Order(" + PAIRS + ", [Measures].[Amount], BDESC)", 4);
            counts(world, "CrossJoin(" + CATEGORIES + ", " + SUBCATEGORIES + ", " + COLORS + ")", 4);
        }
    }

    /** q68 T: of two tuples written out the one no row carries falls. */
    @Test
    void aTupleWrittenOutThatNoRowCarriesFallsFromTheSet() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[T] AS Count(" + WRITTEN_OUT + ") SELECT {[Measures].[T]} ON 0 FROM [Sales]");
            assertThatMdx(run).cell(on("Measures", "T")).hasNumber(1);
        }
    }

    /** q73: members of one hierarchy listed in a formula stay under a sister slicer; EXISTING narrows them. */
    @Test
    void theSlicerTakesNoPartInAFormula() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[C] AS Count({[Product].[Subcategory].[Sail], [Product].[Subcategory].[Rakes]})"
                    + " MEMBER [Measures].[E] AS Count(EXISTING {[Product].[Subcategory].[Sail], [Product].[Subcategory].[Rakes]})"
                    + " SELECT {[Measures].[C], [Measures].[E]} ON 0 FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(run).cell(on("Measures", "C")).hasNumber(2);
            assertThatMdx(run).cell(on("Measures", "E")).hasNumber(1);
        }
    }

    /** With the switch off every pair and every tuple written out stays, as Mondrian counts them. */
    @Test
    void withTheSwitchOffEveryTupleStays() {
        try (World world = world()) {
            world.context().putConfigValue(ConfigConstants.AUTO_EXISTS, false);
            counts(world, PAIRS, 8);
            counts(world, WRITTEN_OUT, 2);
        }
    }
}
