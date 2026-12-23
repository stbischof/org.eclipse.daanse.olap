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
package org.eclipse.daanse.olap.itests.function.existence;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * CachedExists picks, row by row, the tuples of a set whose members lie under the members of a tuple; the set is
 * split once per name and level and every row reads its own part.
 *
 * <pre>
 * Product: Food (apple, bread), Drink (beer, cola)    Geo: DE (Berlin, Jena), FR (Paris, Lyon)
 * apple/Berlin 1, bread/Paris 2, beer/Berlin 4, cola/Jena 8, apple/Lyon 16
 * Food 19 = DE 1 + FR 18, Drink 12 = DE 12
 * </pre>
 */
class CachedExistsPerRowTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Category").level("Item")))
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Product", "Food", "apple").at("Geo", "DE", "Berlin").value("Amount", 1).add()
                        .fact("Sales").at("Product", "Food", "bread").at("Geo", "FR", "Paris").value("Amount", 2).add()
                        .fact("Sales").at("Product", "Drink", "beer").at("Geo", "DE", "Berlin").value("Amount", 4).add()
                        .fact("Sales").at("Product", "Drink", "cola").at("Geo", "DE", "Jena").value("Amount", 8).add()
                        .fact("Sales").at("Product", "Food", "apple").at("Geo", "FR", "Lyon").value("Amount", 16).add());
    }

    private static final String ITEMS = "[Product].[Product].[Item].Members";

    @Test
    void eachRowSumsTheTuplesUnderItsOwnMember() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[X] AS 'Sum(CachedExists(" + ITEMS
                    + ", ([Product].[Product].CurrentMember), \"items\"), [Measures].[Amount])'"
                    + " SELECT {[Measures].[X]} ON 0, [Product].[Product].[Category].Members ON 1 FROM [Sales]");
            assertThatMdx(run).cell(on("Product", "Food"), on("Measures", "X")).hasNumber(19);
            assertThatMdx(run).cell(on("Product", "Drink"), on("Measures", "X")).hasNumber(12);
        }
    }

    @Test
    void aTupleOfTwoHierarchiesMatchesEachOfThem() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[X] AS 'Sum(CachedExists(CrossJoin(" + ITEMS
                    + ", [Geo].[Geo].[City].Members), ([Product].[Product].CurrentMember, [Geo].[Geo].CurrentMember),"
                    + " \"pairs\"), [Measures].[Amount])' SELECT {[Measures].[X]} ON 0,"
                    + " CrossJoin([Product].[Product].[Category].Members, [Geo].[Geo].[Country].Members) ON 1"
                    + " FROM [Sales]");
            assertThatMdx(run).cell(on("Product", "Food"), on("Geo", "DE"), on("Measures", "X")).hasNumber(1);
            assertThatMdx(run).cell(on("Product", "Food"), on("Geo", "FR"), on("Measures", "X")).hasNumber(18);
            assertThatMdx(run).cell(on("Product", "Drink"), on("Geo", "DE"), on("Measures", "X")).hasNumber(12);
            assertThatMdx(run).cell(on("Product", "Drink"), on("Geo", "FR"), on("Measures", "X")).isEmpty();
        }
    }

    @Test
    void aTupleNothingLiesUnderGivesAnEmptySet() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[N] AS 'Count(CachedExists({[Product].[Product].[Food].[apple]},"
                    + " ([Product].[Product].[Drink]), \"one\"))' SELECT {[Measures].[N]} ON 0 FROM [Sales]");
            assertThatMdx(run).cell(on("Measures", "N")).hasNumber(0);
        }
    }

    @Test
    void aHierarchyOfTheTupleThatTheSetLacksIsRefused() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[N] AS 'Count(CachedExists(" + ITEMS
                    + ", ([Geo].[Geo].[DE]), \"items\"))' SELECT {[Measures].[N]} ON 0 FROM [Sales]");
            // the whole query fails, not only the cell: the split is built once for every row, so no row could read it
            assertThatMdx(run).fails().withMessageContaining("Hierarchy in <Tuple> not present in <Set>");
        }
    }

    @Test
    void twoNamesOnRowsAndColumnsSplitTheirSetsApart() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[ByProduct] AS 'Count(CachedExists(" + ITEMS
                    + ", ([Product].[Product].CurrentMember), \"p\"))'"
                    + " MEMBER [Measures].[ByGeo] AS 'Count(CachedExists([Geo].[Geo].[City].Members,"
                    + " ([Geo].[Geo].CurrentMember), \"g\"))'"
                    + " SELECT {[Measures].[ByProduct], [Measures].[ByGeo]} ON 0,"
                    + " CrossJoin([Product].[Product].[Category].Members, [Geo].[Geo].[Country].Members) ON 1"
                    + " FROM [Sales]");
            assertThatMdx(run).cell(on("Product", "Food"), on("Geo", "FR"), on("Measures", "ByProduct")).hasNumber(2);
            assertThatMdx(run).cell(on("Product", "Food"), on("Geo", "FR"), on("Measures", "ByGeo")).hasNumber(2);
            assertThatMdx(run).cell(on("Product", "Drink"), on("Geo", "DE"), on("Measures", "ByProduct")).hasNumber(2);
            assertThatMdx(run).cell(on("Product", "Drink"), on("Geo", "DE"), on("Measures", "ByGeo")).hasNumber(2);
        }
    }

    @Test
    void theSameNameOverAnotherSetDoesNotReadTheOldSplit() {
        try (World world = world()) {
            var run = world.run("WITH MEMBER [Measures].[All] AS 'Count(CachedExists(" + ITEMS
                    + ", ([Product].[Product].CurrentMember), \"s\"))'"
                    + " MEMBER [Measures].[Apple] AS 'Count(CachedExists({[Product].[Product].[Food].[apple]},"
                    + " ([Product].[Product].CurrentMember), \"s\"))'"
                    + " SELECT {[Measures].[All], [Measures].[Apple]} ON 0, {[Product].[Product].[Food]} ON 1"
                    + " FROM [Sales]");
            assertThatMdx(run).cell(on("Product", "Food"), on("Measures", "All")).hasNumber(2);
            assertThatMdx(run).cell(on("Product", "Food"), on("Measures", "Apple")).hasNumber(1);
        }
    }
}
