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
 * Auto-exists as Analysis Services does it: an axis and a named set under a member of another hierarchy of the same
 * dimension in the slicer or the subcube show only the members that stand in rows of the dimension with it -- deep, so
 * that Tail, TopCount and Order see the narrowed set; the formula of a cell counts the whole level; All members stay;
 * an Aggregate member of the slicer narrows as its set, any other calculated member not at all. Off
 * ({@code autoExists=false}) every hierarchy is read whole.
 *
 * <pre>
 * Product: Category Boats, Garden;  Subcategory Sail, Motor (Boats), Rakes, Spades (Garden; Spades without a fact)
 *          Categories (user hierarchy): Category > Subcategory
 * Sales: Boats/Sail 10, Boats/Motor 20, Garden/Rakes 3
 * </pre>
 */
class AnAxisIsNarrowedByTheRowsOfItsDimensionTest {

    private static CatalogDef shop() {
        return Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Product", d -> d
                        .hierarchy("Category", h -> h.allMember("All Categories").level("Category"))
                        .hierarchy("Subcategory", h -> h.allMember("All Subcategories").level("Subcategory"))
                        .hierarchy("Categories", h -> h.allMember("All Products").level("Category").level("Subcategory")))
                .measure("Amount")).build();
    }

    private static void fill(MemoryStore store) {
        store.fact("Sales").atHierarchy("Product", "Category", "Boats").atHierarchy("Product", "Subcategory", "Sail")
                .atHierarchy("Product", "Categories", "Boats", "Sail").value("Amount", 10).add()
                .fact("Sales").atHierarchy("Product", "Category", "Boats").atHierarchy("Product", "Subcategory", "Motor")
                .atHierarchy("Product", "Categories", "Boats", "Motor").value("Amount", 20).add()
                .fact("Sales").atHierarchy("Product", "Category", "Garden").atHierarchy("Product", "Subcategory", "Rakes")
                .atHierarchy("Product", "Categories", "Garden", "Rakes").value("Amount", 3).add();
        store.members("Product", "Subcategory").add("Spades");
        store.members("Product", "Categories").add("Garden", "Spades");
        store.rows("Product")
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Sail").at("Categories", "Boats", "Sail"))
                .row(r -> r.at("Category", "Boats").at("Subcategory", "Motor").at("Categories", "Boats", "Motor"))
                .row(r -> r.at("Category", "Garden").at("Subcategory", "Rakes").at("Categories", "Garden", "Rakes"))
                .row(r -> r.at("Category", "Garden").at("Subcategory", "Spades").at("Categories", "Garden", "Spades"));
    }

    private static World world() {
        return World.of(shop(), AnAxisIsNarrowedByTheRowsOfItsDimensionTest::fill);
    }

    private static final String SUBCATEGORIES = "[Product].[Subcategory].[Subcategory].Members";

    /** q01: the level under a sister member in the slicer shows the members that share rows with it. */
    @Test
    void theLevelUnderASisterMemberInTheSlicerShowsTheMembersThatShareRows() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(run).rows().hasNames("Sail", "Motor");
        }
    }

    /** q02, q18: the rows of the dimension, not the facts -- Spades has no sale and stays under Garden. */
    @Test
    void aMemberWithoutAFactStaysWhenARowCarriesIt() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM [Sales] WHERE [Product].[Category].[Garden]");
            assertThatMdx(run).rows().hasNames("Rakes", "Spades");
            assertThatMdx(run).cell(on("Subcategory", "Spades"), on("Measures", "Amount")).isEmpty();
        }
    }

    /** q10, q38: deep, not shallow -- Tail and TopCount see the narrowed set. */
    @Test
    void tailAndTopCountSeeTheNarrowedSet() {
        try (World world = world()) {
            var tail = world.run("SELECT {[Measures].[Amount]} ON 0, Tail(" + SUBCATEGORIES + ", 3) ON 1 FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(tail).rows().hasNames("Sail", "Motor");
            var top = world.run("SELECT {[Measures].[Amount]} ON 0, TopCount(" + SUBCATEGORIES + ", 1, [Measures].[Amount]) ON 1 FROM [Sales] WHERE [Product].[Category].[Garden]");
            assertThatMdx(top).rows().hasNames("Rakes");
        }
    }

    /** q03, q50: a named set is narrowed like an axis, also when a formula counts it; q19: the formula's own set is not. */
    @Test
    void aNamedSetIsNarrowedAndAFormulaCountsTheWholeLevel() {
        try (World world = world()) {
            var run = world.run("WITH SET S AS " + SUBCATEGORIES + " SET C AS [Product].[Category].[Category].Members"
                    + " MEMBER [Measures].[InSet] AS Count(S) MEMBER [Measures].[OwnHierarchy] AS Count(C)"
                    + " MEMBER [Measures].[InFormula] AS Count(" + SUBCATEGORIES + ")"
                    + " SELECT {[Measures].[InSet], [Measures].[OwnHierarchy], [Measures].[InFormula]} ON 0 FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(run).cell(on("Measures", "InSet")).hasNumber(2);
            assertThatMdx(run).cell(on("Measures", "OwnHierarchy")).hasNumber(1);
            assertThatMdx(run).cell(on("Measures", "InFormula")).hasNumber(4);
        }
    }

    /** q05, q20: All members stay on the axis and restrict nothing in the slicer. */
    @Test
    void allMembersStayAndRestrictNothing() {
        try (World world = world()) {
            var axis = world.run("SELECT {[Measures].[Amount]} ON 0, [Product].[Subcategory].Members ON 1 FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(axis).rows().hasNames("All Subcategories", "Sail", "Motor");
            var slicer = world.run("SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM [Sales] WHERE [Product].[Category].[All Categories]");
            assertThatMdx(slicer).rows().hasSize(4);
        }
    }

    /** q07, q08, q14: a user hierarchy and an attribute hierarchy narrow each other, on any level, in both directions. */
    @Test
    void aUserHierarchyAndAnAttributeHierarchyNarrowEachOther() {
        try (World world = world()) {
            var under = world.run("SELECT {[Measures].[Amount]} ON 0, [Product].[Categories].[Subcategory].Members ON 1 FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(under).rows().hasNames("Sail", "Motor");
            var over = world.run("SELECT {[Measures].[Amount]} ON 0, [Product].[Category].[Category].Members ON 1 FROM [Sales] WHERE [Product].[Categories].[Boats].[Sail]");
            assertThatMdx(over).rows().hasNames("Boats");
            var children = world.run("SELECT {[Measures].[Amount]} ON 0, [Product].[Categories].[All Products].Children ON 1 FROM [Sales] WHERE [Product].[Subcategory].[Rakes]");
            assertThatMdx(children).rows().hasNames("Garden");
        }
    }

    /** q15, q75, q39: an Aggregate member narrows as its set, an empty one and an alias member not at all. */
    @Test
    void anAggregateMemberNarrowsAsItsSet() {
        try (World world = world()) {
            String both = "WITH MEMBER [Product].[Category].[Both] AS Aggregate({[Product].[Category].[Boats], [Product].[Category].[Garden]}) ";
            assertThatMdx(world.run(both + "SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM [Sales] WHERE [Product].[Category].[Both]"))
                    .rows().hasNames("Sail", "Motor", "Rakes", "Spades");
            String bikes = "WITH MEMBER [Product].[Category].[Some] AS Aggregate({[Product].[Category].[Boats]}) ";
            assertThatMdx(world.run(bikes + "SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM [Sales] WHERE [Product].[Category].[Some]"))
                    .rows().hasNames("Sail", "Motor");
            String empty = "WITH MEMBER [Product].[Category].[None] AS Aggregate({}) ";
            assertThatMdx(world.run(empty + "SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM [Sales] WHERE [Product].[Category].[None]"))
                    .rows().hasSize(4);
            String alias = "WITH MEMBER [Product].[Category].[Alias] AS [Product].[Category].[Boats] ";
            assertThatMdx(world.run(alias + "SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM [Sales] WHERE [Product].[Category].[Alias]"))
                    .rows().hasSize(4);
        }
    }

    /** q12, q76: a set in the slicer is the union, in the order of the axis set. */
    @Test
    void aSetInTheSlicerIsTheUnion() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM [Sales] WHERE {[Product].[Category].[Garden], [Product].[Category].[Boats]}");
            assertThatMdx(run).rows().hasNames("Sail", "Motor", "Rakes", "Spades");
        }
    }

    /** q11: a subselect narrows like the slicer. */
    @Test
    void aSubselectNarrowsLikeTheSlicer() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM (SELECT {[Product].[Category].[Boats]} ON 0 FROM [Sales])");
            assertThatMdx(run).rows().hasNames("Sail", "Motor");
        }
    }

    /** q17: another dimension is not touched, and the axis narrows nothing on its own. */
    @Test
    void withoutASisterMemberInTheContextNothingIsNarrowed() {
        try (World world = world()) {
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM [Sales]");
            assertThatMdx(run).rows().hasSize(4);
        }
    }

    /** With the switch off the axis stays whole, as Mondrian read it. */
    @Test
    void withTheSwitchOffTheAxisStaysWhole() {
        try (World world = world()) {
            world.context().putConfigValue(ConfigConstants.AUTO_EXISTS, false);
            var run = world.run("SELECT {[Measures].[Amount]} ON 0, " + SUBCATEGORIES + " ON 1 FROM [Sales] WHERE [Product].[Category].[Boats]");
            assertThatMdx(run).rows().hasNames("Sail", "Motor", "Rakes", "Spades");
        }
    }
}
