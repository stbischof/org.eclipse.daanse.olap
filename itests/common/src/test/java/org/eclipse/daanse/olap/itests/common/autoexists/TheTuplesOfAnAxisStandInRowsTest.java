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
 * Auto-exists on the tuples themselves (both public servers alike): a tuple on
 * an axis or in a named set exists only when a row of the dimension carries its members of every hierarchy of that
 * dimension together with the members of the slicer and the subcube -- a member listed explicitly that shares no
 * row with the slicer falls silently, a crossjoin of two hierarchies of one dimension holds the pairs a row carries,
 * an explicit tuple without a row falls. A slicer tuple of two hierarchies is their intersection; one that no row
 * carries leaves the axes of its dimension empty, without an error. The formula of a cell counts the whole level,
 * also while an axis is sorted by it.
 *
 * <pre>
 * Product: Category Boats, Garden;  Subcategory Sail, Motor (Boats), Rakes, Spades (Garden; Spades without a fact)
 *          Color Black (Sail, Rakes, Spades), Silver (Motor)
 * Sales: Boats/Sail/Black 10, Boats/Motor/Silver 20, Garden/Rakes/Black 3
 * </pre>
 */
class TheTuplesOfAnAxisStandInRowsTest {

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
        return World.of(shop(), TheTuplesOfAnAxisStandInRowsTest::fill);
    }

    private static final String CATEGORIES = "[Product].[Category].[Category].Members";
    private static final String SUBCATEGORIES = "[Product].[Subcategory].[Subcategory].Members";
    private static final String PAIRS = "CrossJoin(" + CATEGORIES + ", " + SUBCATEGORIES + ")";

    /** q09: a member listed explicitly that shares no row with the slicer member falls silently. */
    @Test
    void anExplicitMemberThatSharesNoRowWithTheSlicerFalls() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, {[Product].[Subcategory].[Sail], [Product].[Subcategory].[Rakes]} ON 1"
                    + " FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(run).rows().hasNames("Sail");
        }
    }

    /** q04: a crossjoin of two hierarchies of one dimension holds the pairs a row carries, not every pair. */
    @Test
    void aCrossJoinOfTwoHierarchiesOfOneDimensionHoldsThePairsThatShareARow() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, " + PAIRS + " ON 1 FROM [Sales]");
            assertThatMdx(run).rows().hasNames("Boats / Sail", "Boats / Motor", "Garden / Rakes", "Garden / Spades");
        }
    }

    /** q23: an explicit tuple that no row carries falls. */
    @Test
    void anExplicitTupleWithoutARowFalls() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, {([Product].[Category].[Boats], [Product].[Subcategory].[Rakes]),"
                    + " ([Product].[Category].[Boats], [Product].[Subcategory].[Motor])} ON 1 FROM [Sales]");
            assertThatMdx(run).rows().hasNames("Boats / Motor");
        }
    }

    /** q21: under a sister member in the slicer the pairs of a crossjoin share a row with it too. */
    @Test
    void aCrossJoinUnderASisterSlicerHoldsThePairsThatShareARowWithIt() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, " + PAIRS + " ON 1 FROM [Sales] WHERE [Product].[Color].[Silver]");
            assertThatMdx(run).rows().hasNames("Boats / Motor");
        }
    }

    /** q45: a slicer tuple of two sisters narrows to the rows that carry both. */
    @Test
    void aSlicerTupleOfTwoSistersIsTheirIntersection() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, [Product].[Color].[Color].Members ON 1"
                    + " FROM [Sales] WHERE ([Product].[Category].[Boats], [Product].[Subcategory].[Sail])");
            assertThatMdx(run).rows().hasNames("Black");
            assertThatMdx(run).cell(on("Color", "Black"), on("Measures", "Amount")).hasNumber(10);
        }
    }

    /** q13: a slicer tuple no row carries leaves the axis of its dimension empty and the other axes as they are. */
    @Test
    void aSlicerTupleWithoutARowLeavesTheAxisOfItsDimensionEmpty() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, [Product].[Color].[Color].Members ON 1"
                    + " FROM [Sales] WHERE ([Product].[Category].[Boats], [Product].[Subcategory].[Rakes])");
            assertThatMdx(run).succeeded();
            assertThatMdx(run).columns().hasNames("Amount");
            assertThatMdx(run).rows().isEmpty();
        }
    }

    /** R3 with R5: a named set of explicit members is narrowed as an axis is, also when a formula counts it. */
    @Test
    void aNamedSetOfExplicitMembersIsNarrowedLikeAnAxis() {
        try (World world = world()) {
            var run = world.run("WITH SET S AS {[Product].[Subcategory].[Sail], [Product].[Subcategory].[Rakes]}"
                    + " MEMBER [Measures].[N] AS Count(S) SELECT {[Measures].[N]} ON 0 FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(run).cell(on("Measures", "N")).hasNumber(1);
        }
    }

    /** q19, q26: the formula of a cell counts the whole level, also while the axis is sorted by it. */
    @Test
    void aFormulaTheAxisIsSortedByCountsTheWholeLevel() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[C] AS Count(" + SUBCATEGORIES + ")"
                    + " SELECT {[Measures].[C]} ON 0, Order(" + CATEGORIES + ", [Measures].[C], BDESC) ON 1"
                    + " FROM [Sales] WHERE [Product].[Subcategory].[Rakes]");
            assertThatMdx(run).rows().hasNames("Garden");
            assertThatMdx(run).cell(on("Category", "Garden"), on("Measures", "C")).hasNumber(4);
        }
    }

    /** With the switch off every pair of the crossjoin stays, as Mondrian read it. */
    @Test
    void withTheSwitchOffEveryPairStays() {
        try (World world = world()) {
            world.context().putConfigValue(ConfigConstants.AUTO_EXISTS, false);
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, " + PAIRS + " ON 1 FROM [Sales]");
            assertThatMdx(run).rows().hasSize(8);
        }
    }
}
