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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.function.nonempty;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;


import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * NON EMPTY on an axis: which positions go, against which context, in which order the rest stays.
 *
 * <pre>
 * Geo: All > Country > City   DE > Jena, Erfurt;  FR > Paris;  IT > Rome (no fact)
 * Time: All > Year   2023, 2024, 2025 (no fact)        Product: Tea, Mug, Pen (no fact)
 * facts: Jena 2023 Tea 10/1 | Erfurt 2023 Mug 30/3 | Paris 2024 Tea 5/1 | Jena 2024 Mug 20/2 (Amount/Units)
 * Stock cube: Item Cup 100, Pot 7 (OnHand);  virtual cube Both
 * </pre>
 */
class NonEmptyAxisTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(catalog(), NonEmptyAxisTest::fill));

    static CatalogDef catalog() {
        return Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                        .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year")))
                        .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                        .measure("Amount").measure("Units")
                        .calculatedMember("Seven", "7", m -> m.hierarchy("[Measures]"))
                        .calculatedMember("OnlyTea", "IIf([Product].[Product].CurrentMember.Name = \"Tea\", [Measures].[Amount], NULL)", m -> m.hierarchy("[Measures]"))
                        .calculatedMember("Prev", "([Measures].[Amount], [Time].[Time].CurrentMember.PrevMember)", m -> m.hierarchy("[Measures]"))
                        .calculatedMember("In2023", "([Measures].[Amount], [Time].[Time].[2023])", m -> m.hierarchy("[Measures]"))
                        .calculatedMember("AvgCity", "Avg([Geo].[Geo].[City].Members, [Measures].[Amount])", m -> m.hierarchy("[Measures]"))
                        .calculatedMember("UnderTea", "IIf([Measures].CurrentMember.Name = \"Units\", 99, NULL)", m -> m.hierarchy("[Geo].[Geo]"))
                        .calculatedMember("DEsum", "Sum({[Geo].[Geo].[DE]})", m -> m.hierarchy("[Geo].[Geo]"))
                        .calculatedMember("ITsum", "Sum({[Geo].[Geo].[IT]})", m -> m.hierarchy("[Geo].[Geo]")))
                .cube("Stock", c -> c
                        .dimension("Item", d -> d.hierarchy(h -> h.allMember("All Item").level("Item")))
                        .measure("OnHand"))
                .virtualCube("Both", c -> c.cube("Sales", false).cube("Stock", false).measure("Sales", "Amount").measure("Stock", "OnHand"))
                .virtualCube("BothTotal", c -> c.cube("Sales", false).cube("Stock", false).measure("Sales", "Amount").measure("Stock", "OnHand")
                        .calculatedMember("Total", "[Measures].[Amount] + [Measures].[OnHand]", m -> m.hierarchy("[Measures]"))
                        .defaultMeasure("Total"))
                .build();
    }

    static void fill(MemoryStore store) {
        store.fact("Sales").at("Geo", "DE", "Jena").at("Time", "2023").at("Product", "Tea").value("Amount", 10).value("Units", 1).add()
                .fact("Sales").at("Geo", "DE", "Erfurt").at("Time", "2023").at("Product", "Mug").value("Amount", 30).value("Units", 3).add()
                .fact("Sales").at("Geo", "FR", "Paris").at("Time", "2024").at("Product", "Tea").value("Amount", 5).value("Units", 1).add()
                .fact("Sales").at("Geo", "DE", "Jena").at("Time", "2024").at("Product", "Mug").value("Amount", 20).value("Units", 2).add()
                .fact("Stock").at("Item", "Cup").value("OnHand", 100).add()
                .fact("Stock").at("Item", "Pot").value("OnHand", 7).add();
        store.members("Geo").add("IT", "Rome");
        store.members("Time").add("2025");
        store.members("Product").add("Pen");
    }

    private static final String CITIES = "[Geo].[Geo].[City].Members", YEARS = "[Time].[Time].[Year].Members", PRODUCTS = "[Product].[Product].[Product].Members";

    // ---- 001 which positions go, on which axis ---------------------------------------------------------------

    @Test
    void eachAxisFiltersAgainstTheOther(World world) {
        var rowsOnly = world.run("SELECT " + YEARS + " ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales]");
        assertThatMdx(rowsOnly).columns().hasNames("2023", "2024", "2025");
        assertThatMdx(rowsOnly).rows().hasNames("Jena", "Erfurt", "Paris");
        var columnsOnly = world.run("SELECT NON EMPTY " + YEARS + " ON 0, " + CITIES + " ON 1 FROM [Sales]");
        assertThatMdx(columnsOnly).columns().hasNames("2023", "2024");
        assertThatMdx(columnsOnly).rows().hasNames("Jena", "Erfurt", "Paris", "Rome");
        var both = world.run("SELECT NON EMPTY " + YEARS + " ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales]");
        assertThatMdx(both).columns().hasNames("2023", "2024");
        assertThatMdx(both).rows().hasNames("Jena", "Erfurt", "Paris");
        // several measures: a position stays as soon as one measure has a value
        var measures = world.run("SELECT {[Measures].[OnlyTea], [Measures].[Units]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales]");
        assertThatMdx(measures).rows().hasNames("Jena", "Erfurt", "Paris");
        var teaOnly = world.run("SELECT {[Measures].[OnlyTea]} ON 0, NON EMPTY CrossJoin(" + CITIES + ", " + PRODUCTS + ") ON 1 FROM [Sales]");
        assertThatMdx(teaOnly).rows().hasSize(2);
    }

    // ---- 002 NON EMPTY before a CrossJoin ------------------------------------------------------------------------

    @Test
    void nonEmptyCrossJoinAgainstSlicerAndOtherAxis(World world) {
        // Jena has 2024 facts, but none for Tea in 2024: with the slicer and the other axis the tuple goes
        var sliced = world.run("SELECT {[Product].[Product].[Tea]} ON 0, NON EMPTY CrossJoin(" + CITIES + ", {[Time].[Time].[2024]}) ON 1 FROM [Sales]");
        assertThatMdx(sliced).rows().hasUniqueNames("[Geo].[Geo].[FR].[Paris] / [Time].[Time].[2024]");
        var slicer = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY CrossJoin(" + CITIES + ", {[Time].[Time].[2024]}) ON 1 FROM [Sales] WHERE [Product].[Product].[Mug]");
        assertThatMdx(slicer).rows().hasUniqueNames("[Geo].[Geo].[DE].[Jena] / [Time].[Time].[2024]");
        var function = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY NonEmptyCrossJoin(" + CITIES + ", {[Time].[Time].[2024]}) ON 1 FROM [Sales] WHERE [Product].[Product].[Mug]");
        assertThatMdx(function).rows().hasUniqueNames("[Geo].[Geo].[DE].[Jena] / [Time].[Time].[2024]");
        var single = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY CrossJoin({[Time].[Time].[2024]}, [Geo].[Geo].[DE].Children) ON 1 FROM [Sales]");
        var viaSlicer = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY [Geo].[Geo].[DE].Children ON 1 FROM [Sales] WHERE [Time].[Time].[2024]");
        assertThatMdx(single).rows().hasSize(1);
        assertThatMdx(viaSlicer).rows().hasNames("Jena");
    }

    // ---- 003 set forms over several levels --------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "[Geo].[Geo].Members                                                   ; All Geo,DE,Jena,Erfurt,FR,Paris",
            "[Geo].[Geo].[All Geo].Children                                        ; DE,FR",
            "Descendants([Geo].[Geo].[All Geo], [Geo].[Geo].[City], SELF_AND_BEFORE) ; All Geo,DE,Jena,Erfurt,FR,Paris",
            "Hierarchize(Union({[Geo].[Geo].[All Geo]}, [Geo].[Geo].[All Geo].Children)) ; All Geo,DE,FR",
            "[Geo].[Geo].[IT].Children                                             ; ''",
            "Descendants([Geo].[Geo].[IT])                                         ; ''" })
    void onEveryLevelOnlyTheMembersWithAValueStay(String set, String expected, World world) {
        var result = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY " + set + " ON 1 FROM [Sales]");
        if (expected.isEmpty()) {
            assertThatMdx(result).rows().isEmpty();
        } else {
            assertThatMdx(result).rows().hasNames(expected.split(","));
        }
    }

    @Test
    void aNamedSetWithTheAllMemberAndTheAllWithoutATotal(World world) {
        assertThatMdx(world.run("WITH SET [S] AS 'Union({[Geo].[Geo].[All Geo]}, " + CITIES + ")' SELECT {[Measures].[Amount]} ON 0, NON EMPTY [S] ON 1 FROM [Sales]"))
                .rows().hasNames("All Geo", "Jena", "Erfurt", "Paris");
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY {[Geo].[Geo].[All Geo], [Geo].[Geo].[IT]} ON 1 FROM [Sales] WHERE [Product].[Product].[Pen]")).rows().isEmpty();
    }

    // ---- 004 a hierarchy on no axis: its default member, or the redirected member -------------------------------------

    @Test
    void aHierarchyOnNoAxisIsCheckedAtItsDefaultOrWhereAMeasureSendsIt(World world) {
        // Product is on no axis: NON EMPTY checks at All Product
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales]")).rows().hasNames("Jena", "Erfurt", "Paris");
        // In2023 sends Time to 2023: Paris (only 2024 facts) goes, 2024 rows show the 2023 value
        var redirected = world.run("SELECT {[Measures].[In2023]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales] WHERE [Time].[Time].[2024]");
        assertThatMdx(redirected).rows().hasNames("Jena", "Erfurt");
        assertThatMdx(redirected).cell(on("Geo", "Jena"), on("Measures", "In2023")).hasValue(10);
        // a parameter's default member as the redirect
        var parameter = world.run("WITH MEMBER [Measures].[AtP] AS '([Measures].[Amount], Parameter(\"Y\", [Time].[Time], [Time].[Time].[2023], \"the year\"))' "
                + "SELECT {[Measures].[AtP]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales] WHERE [Time].[Time].[2024]");
        assertThatMdx(parameter).rows().hasNames("Jena", "Erfurt");
    }

    @Test
    void aHierarchyWithoutAllIsCheckedAtItsFirstMember() {
        var catalog = Olap.catalog("NoAll")
                .cube("Sales", c -> c
                        .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("City")))
                        .dimension("Kind", d -> d.hierarchy(h -> h.noAllMember().level("Kind")))
                        .measure("Amount"))
                .build();
        try (World noAll = World.of(catalog, store -> {
            store.fact("Sales").at("Geo", "Jena").at("Kind", "retail").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "Paris").at("Kind", "wholesale").value("Amount", 5).add();
        })) {
            // the first member "retail" is the default: only Jena has a value there
            assertThatMdx(noAll.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY [Geo].[Geo].[City].Members ON 1 FROM [Sales]")).rows().hasNames("Jena");
        }
    }

    // ---- 005 a calculated measure decides by its value ----------------------------------------------------------------------

    @Test
    void aCalculatedMeasureDecidesByItsEvaluatedValue(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[OnlyTea]} ON 0, NON EMPTY CrossJoin(" + CITIES + ", " + PRODUCTS + ") ON 1 FROM [Sales]")).rows().hasUniqueNames(
                "[Geo].[Geo].[DE].[Jena] / [Product].[Product].[Tea]", "[Geo].[Geo].[FR].[Paris] / [Product].[Product].[Tea]");
        var slicerMeasure = world.run("SELECT NON EMPTY " + PRODUCTS + " ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales] WHERE [Measures].[OnlyTea]");
        assertThatMdx(slicerMeasure).columns().hasNames("Tea");
        assertThatMdx(slicerMeasure).rows().hasNames("Jena", "Paris");
        assertThatMdx(world.run("SELECT {[Measures].[Seven]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales]")).rows().hasNames("Jena", "Erfurt", "Paris", "Rome");
        var prev = world.run("SELECT {[Measures].[Prev]} ON 0, NON EMPTY " + YEARS + " ON 1 FROM [Sales]");
        assertThatMdx(prev).rows().hasNames("2024", "2025");
        assertThatMdx(prev).cell(on("Time", "2025"), on("Measures", "Prev")).hasValue(25);
        // the default measure without facts does not decide when the query names another measure
        assertThatMdx(world.run("SELECT {[Measures].[Units]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales] WHERE [Product].[Product].[Mug]")).rows().hasNames("Jena", "Erfurt");
    }

    // ---- 006 a virtual cube ---------------------------------------------------------------------------------------------------

    @Test
    void aVirtualCubeKeepsATupleWithAnyMeasure(World world) {
        var result = world.run("SELECT {[Measures].[Amount], [Measures].[OnHand]} ON 0, NON EMPTY CrossJoin({[Geo].[Geo].[All Geo], [Geo].[Geo].[DE]}, {[Item].[Item].[All Item], [Item].[Item].[Cup]}) ON 1 FROM [Both]");
        assertThatMdx(result).rows().hasUniqueNames(
                "[Geo].[Geo].[All Geo] / [Item].[Item].[All Item]", "[Geo].[Geo].[All Geo] / [Item].[Item].[Cup]",
                "[Geo].[Geo].[DE] / [Item].[Item].[All Item]");
        assertThatMdx(result).cell(on("Geo", "DE"), on("Item", "All Item"), on("Measures", "OnHand")).isEmpty();
        assertThatMdx(result).cell(on("Geo", "All Geo"), on("Item", "Cup"), on("Measures", "Amount")).isEmpty();
        var quotient = world.run("WITH MEMBER [Measures].[PerItem] AS '[Measures].[Amount] / [Measures].[OnHand]' SELECT {[Measures].[PerItem]} ON 0, NON EMPTY {[Geo].[Geo].[All Geo], [Geo].[Geo].[DE], [Geo].[Geo].[IT]} ON 1 FROM [Both]");
        // DE: 60 / empty is infinite, not empty (the null denominator gives a number unless configured otherwise); IT: empty / empty is empty
        assertThatMdx(quotient).rows().hasNames("All Geo", "DE");
    }

    /**
     * A calculated default measure decides NON EMPTY where the query names no measure (allowed and in effect).
     * Total = Amount + OnHand: empty only where both are, so DE under Cup (Amount has no Item, OnHand no Geo) and IT
     * (no facts) drop out.
     */
    @Test
    void aCalculatedDefaultMeasureOfAVirtualCubeDecidesNonEmpty(World world) {
        var result = world.run("SELECT NON EMPTY CrossJoin({[Geo].[Geo].[All Geo], [Geo].[Geo].[DE], [Geo].[Geo].[IT]}, "
                + "{[Item].[Item].[All Item], [Item].[Item].[Cup]}) ON 0 FROM [BothTotal]");
        assertThatMdx(result).columns().hasUniqueNames(
                "[Geo].[Geo].[All Geo] / [Item].[Item].[All Item]", "[Geo].[Geo].[All Geo] / [Item].[Item].[Cup]",
                "[Geo].[Geo].[DE] / [Item].[Item].[All Item]");
        assertThatMdx(result).cell(on("Geo", "DE"), on("Item", "All Item")).hasValue(60);
        assertThatMdx(result).cell(on("Geo", "All Geo"), on("Item", "Cup")).hasValue(100);
    }

    /**
     * NON EMPTY in a virtual cube over measures of two base cubes keeps every tuple with facts in at least one of them:
     * the all member of a hierarchy the base cube does not know does not restrict, a calculated measure of the query
     * over one base measure keeps that measure's tuples, ValidMeasure reads the measure above the foreign hierarchy,
     * and the three-way crossjoin and TopPercent keep the same tuples (over MDX in the provider).
     */
    @Test
    void aVirtualCubeKeepsWhatAnyOfItsMeasuresHasInEveryForm(World world) {
        String both = "{[Measures].[Amount], [Measures].[OnHand]} ON 0, ";
        assertThatMdx(world.run("SELECT " + both + "NON EMPTY [Item].[Item].[Item].Members ON 1 FROM [Both]")).rows()
                .hasNames("Cup", "Pot");
        assertThatMdx(world.run("SELECT " + both + "NON EMPTY CrossJoin(CrossJoin({[Geo].[Geo].[All Geo], [Geo].[Geo].[DE]}, "
                + "{[Item].[Item].[All Item], [Item].[Item].[Cup]}), {[Time].[Time].[2023], [Time].[Time].[2025]}) ON 1 FROM [Both]"))
                .rows().hasUniqueNames(
                        "[Geo].[Geo].[All Geo] / [Item].[Item].[All Item] / [Time].[Time].[2023]",
                        "[Geo].[Geo].[DE] / [Item].[Item].[All Item] / [Time].[Time].[2023]");
        assertThatMdx(world.run("SELECT " + both + "NON EMPTY TopPercent(CrossJoin({[Geo].[Geo].[All Geo], [Geo].[Geo].[DE], "
                + "[Geo].[Geo].[IT]}, {[Item].[Item].[All Item], [Item].[Item].[Cup]}), 100, [Measures].[OnHand]) ON 1 FROM [Both]"))
                // TopPercent 100 by OnHand takes the tuples until their OnHand adds up to all of it: 107 and 100
                .rows().hasUniqueNames("[Geo].[Geo].[All Geo] / [Item].[Item].[All Item]",
                        "[Geo].[Geo].[All Geo] / [Item].[Item].[Cup]");
        assertThatMdx(world.run("WITH MEMBER [Measures].[Twice] AS '[Measures].[OnHand] * 2' "
                + "SELECT {[Measures].[Twice]} ON 0, NON EMPTY [Item].[Item].[Item].Members ON 1 FROM [Both]")).rows()
                .hasNames("Cup", "Pot");
        var valid = world.run("WITH MEMBER [Measures].[AnyItem] AS 'ValidMeasure([Measures].[Amount])' "
                + "SELECT {[Measures].[AnyItem]} ON 0, NON EMPTY [Item].[Item].[Item].Members ON 1 FROM [Both]");
        assertThatMdx(valid).rows().hasNames("Cup", "Pot");
        assertThatMdx(valid).cell(on("Item", "Pot"), on("Measures", "AnyItem")).hasValue(65);
    }

    // ---- 007 a filter over the whole level; nothing left ----------------------------------------------------------------------

    @Test
    void aLevelWideValueIsTheSameInEveryRowAndAnEmptyFilterGivesEmptyAxes(World world) {
        var avg = world.run("SELECT {[Measures].[Amount], [Measures].[AvgCity]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales]");
        assertThatMdx(avg).cell(on("Geo", "Jena"), on("Measures", "AvgCity")).hasValue(65.0 / 3);
        assertThatMdx(avg).cell(on("Geo", "Paris"), on("Measures", "AvgCity")).hasValue(65.0 / 3);
        var none = world.run("SELECT NON EMPTY " + YEARS + " ON 0, NON EMPTY Filter(" + CITIES + ", [Measures].[Amount] > 1000) ON 1 FROM [Sales] WHERE [Product].[Product].[Tea]");
        assertThatMdx(none).rows().isEmpty();
        assertThatMdx(none).columns().isEmpty();
    }

    // ---- 008 TopCount under NON EMPTY -------------------------------------------------------------------------------------------

    @Test
    void topCountChoosesFirstAndNonEmptyRemovesAfterwards(World world) {
        // TopCount by Amount over all products: Erfurt, Jena, Paris; under Tea only Jena and Paris have a value
        var ordered = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY TopCount(" + CITIES + ", 3, [Measures].[Amount]) ON 1 FROM [Sales] WHERE [Product].[Product].[Tea]");
        assertThatMdx(ordered).rows().hasNames("Jena", "Paris");
        var head = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY TopCount(" + CITIES + ", 2) ON 1 FROM [Sales] WHERE [Product].[Product].[Tea]");
        assertThatMdx(head).rows().hasNames("Jena");
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY TopCount({[Geo].[Geo].[IT].[Rome], [Geo].[Geo].[DE].[Jena]}, 1) ON 1 FROM [Sales]")).rows().isEmpty();
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY Head({[Geo].[Geo].[IT].[Rome], [Geo].[Geo].[DE].[Jena]}, 1) ON 1 FROM [Sales]")).rows().isEmpty();
    }

    // ---- 009 NON EMPTY on all axes by configuration -------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({ "true, 2, 3", "false, 3, 4" })
    void theConfigurationSwitchesNonEmptyOnEveryAxis(boolean on, int columns, int rows) {
        try (World world = World.of(catalog(), NonEmptyAxisTest::fill).config("enableNonEmptyOnAllAxis", on)) {
            var result = world.run("SELECT " + YEARS + " ON 0, " + CITIES + " ON 1 FROM [Sales] WHERE [Product].[Product].[All Product]");
            assertThatMdx(result).columns().hasSize(columns);
            assertThatMdx(result).rows().hasSize(rows);
            assertThatMdx(result).cell(on("Geo", "Paris"), on("Time", "2023")).isEmpty();   // a partly filled row keeps its empty cells
        }
    }

    // ---- 011 a calculated member of a non-measure hierarchy ----------------------------------------------------------------------

    @Test
    void aCalculatedMemberWithAValueOnlyUnderOneMeasure(World world) {
        var units = world.run("SELECT {[Measures].[Units]} ON 0, NON EMPTY {[Geo].[Geo].[UnderTea], [Geo].[Geo].[DEsum], [Geo].[Geo].[ITsum]} ON 1 FROM [Sales]");
        assertThatMdx(units).rows().hasNames("UnderTea", "DEsum");
        assertThatMdx(units).cell(on("Geo", "UnderTea"), on("Measures", "Units")).hasValue(99);
        var amount = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY {[Geo].[Geo].[UnderTea], [Geo].[Geo].[DEsum], [Geo].[Geo].[ITsum]} ON 1 FROM [Sales]");
        assertThatMdx(amount).rows().hasNames("DEsum");
        var plain = world.run("SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[UnderTea], [Geo].[Geo].[DEsum], [Geo].[Geo].[ITsum]} ON 1 FROM [Sales]");
        assertThatMdx(plain).cell(on("Geo", "UnderTea"), on("Measures", "Amount")).isEmpty();
        assertThatMdx(plain).cell(on("Geo", "DEsum"), on("Measures", "Amount")).hasValue(60);
        assertThatMdx(plain).cell(on("Geo", "ITsum"), on("Measures", "Amount")).isEmpty();
    }

    // ---- 012 the filtered result's coordinates ----------------------------------------------------------------------------------------

    @Test
    void theFilteredResultMapsCoordinatesAndRefusesOnesOutOfRange(World world) {
        Connection connection = world.connection();
        Result result = connection.execute((Query) connection.parseStatement(
                "SELECT NON EMPTY " + YEARS + " ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales]"));
        try {
            Assertions.assertEquals(2, result.getAxes()[0].getPositions().size());
            Assertions.assertEquals(3, result.getAxes()[1].getPositions().size());
            Assertions.assertEquals(10.0, ((Number) result.getCell(new int[] { 0, 0 }).getValue()).doubleValue());
            Assertions.assertEquals(5.0, ((Number) result.getCell(new int[] { 1, 2 }).getValue()).doubleValue());
            var refused = Assertions.assertThrows(RuntimeException.class, () -> result.getCell(new int[] { 0, 3 }));
            Assertions.assertTrue(refused.getMessage().contains("coordinates out of range"), refused.getMessage());
            Assertions.assertThrows(RuntimeException.class, () -> result.getCell(new int[] { 2, 0 }));
        } finally {
            result.close();
        }
        Result empty = connection.execute((Query) connection.parseStatement(
                "SELECT NON EMPTY {[Measures].[Amount]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales] WHERE [Product].[Product].[Pen]"));
        try {
            Assertions.assertEquals(0, empty.getAxes()[1].getPositions().size());
            Assertions.assertEquals(0, empty.getAxes()[0].getPositions().size());
        } finally {
            empty.close();
        }
    }
}
