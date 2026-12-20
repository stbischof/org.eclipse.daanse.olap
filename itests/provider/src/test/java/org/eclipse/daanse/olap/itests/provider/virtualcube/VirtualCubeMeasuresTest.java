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
package org.eclipse.daanse.olap.itests.provider.virtualcube;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.StoredMeasure;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.VirtualCubeDef;
import org.eclipse.daanse.olap.runtime.RuntimeCube;
import org.eclipse.daanse.olap.runtime.RuntimeMeasureGroup;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * A virtual cube over two base cubes: what a measure shows where its base cube knows the dimension,
 * and where it does not.
 *
 * <pre>
 * dimensions  Product (All > Product): Tea, Mug, Pen(no fact)   Channel (All > Channel): Web, Shop   Store (All > Store): S1, S2
 * Sales   (Product, Channel)  Sold:  Tea/Web 10, Tea/Shop 5, Mug/Web 7            Units: 1, 1, 2
 * Stock   (Product, Store)    OnHand: Tea/S1 100, Mug/S2 30
 * Both = Sales + Stock over Product, Channel, Store;  Ratio = Sold / OnHand (own formula, FORMAT_STRING 0.00)
 * Only = Sales + Stock over Product alone
 * </pre>
 */
class VirtualCubeMeasuresTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(freshWorld());

    static World freshWorld() {
        return World.of(Olap.catalog("Shop")
            .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
            .dimension("Channel", d -> d.hierarchy(h -> h.allMember("All Channel").level("Channel")))
            .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("Store")))
            .cube("Sales", c -> c.dimension("Product").dimension("Channel").measure("Sold").measure("Units"))
            .cube("Stock", c -> c.dimension("Product").dimension("Store").measure("OnHand"))
            .virtualCube("Both", v -> v.cube("Sales", false).cube("Stock", false)
                    .dimension("Product").dimension("Channel").dimension("Store")
                    .measure("Sales", "Sold").measure("Sales", "Units").measure("Stock", "OnHand")
                    .calculatedMember("Ratio", "[Measures].[Sold] / [Measures].[OnHand]", m -> m.formatString("0.00")))
            .virtualCube("Only", v -> v.cube("Sales", false).cube("Stock", false).dimension("Product")
                    .measure("Sales", "Sold").measure("Stock", "OnHand"))
            .virtualCube("Renamed", v -> v.cube("Sales", false).cube("Stock", false).dimension("Product")
                    .measure("SoldPieces", "Sales", "Sold").measure("Stock", "OnHand"))
            .build(), store -> store
                    .fact("Sales").at("Product", "Tea").at("Channel", "Web").value("Sold", 10).value("Units", 1).add()
                    .fact("Sales").at("Product", "Tea").at("Channel", "Shop").value("Sold", 5).value("Units", 1).add()
                    .fact("Sales").at("Product", "Mug").at("Channel", "Web").value("Sold", 7).value("Units", 2).add()
                    .fact("Stock").at("Product", "Tea").at("Store", "S1").value("OnHand", 100).add()
                    .fact("Stock").at("Product", "Mug").at("Store", "S2").value("OnHand", 30).add()
                    .members("Product").add("Pen"));
    }

    private static final String PRODUCTS = "[Product].[Product].[Product].Members";

    // ---- 001 the values of the base cube ----------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Sold   ; Tea ; 15", "Sold   ; Mug ; 7", "OnHand ; Tea ; 100", "OnHand ; Mug ; 30",
            "Sold   ; All Product ; 22", "OnHand ; All Product ; 130" })
    void aMeasureShowsItsBaseCubesValues(String measure, String product, double expected, World world) {
        String member = product.equals("All Product") ? "[Product].[Product].[All Product]" : "[Product].[Product].[" + product + "]";
        String base = measure.equals("Sold") ? "Sales" : "Stock";
        for (String cube : List.of("Both", "Only", base)) {
            assertThatMdx(world.run("SELECT {[Measures].[" + measure + "]} ON 0, {" + member + "} ON 1 FROM [" + cube + "]"))
                    .cell(on("Product", product), on("Measures", measure)).hasValue(expected);
        }
    }

    /**
     * The totals after a level of a dimension the measure's cube does not have was read: rolling the total
     * up from that level's children summed empty cells.
     */
    @Test
    void theTotalStaysAfterAForeignLevelWasRead() {
        try (World fresh = freshWorld()) {
            fresh.run("SELECT {[Measures].[OnHand]} ON 0, [Channel].[Channel].[Channel].Members ON 1 FROM [Both]");
            assertThatMdx(fresh.run("SELECT {[Measures].[OnHand]} ON 0 FROM [Both]")).cell(on("Measures", "OnHand")).hasValue(130);
            fresh.run("SELECT {[Measures].[Sold]} ON 0, [Store].[Store].[Store].Members ON 1 FROM [Both]");
            assertThatMdx(fresh.run("SELECT {[Measures].[Sold]} ON 0 FROM [Both]")).cell(on("Measures", "Sold")).hasValue(22);
        }
    }

    @Test
    void noFactIsEmptyAndTheSetFunctionsAgreeWithTheBaseCube(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[OnHand]} ON 0, {[Product].[Product].[Pen]} ON 1 FROM [Both]")).cell(on("Product", "Pen"), on("Measures", "OnHand")).isEmpty();
        assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0 FROM [Both]")).cell(on("Measures", "Sold")).hasValue(22);
        for (String form : List.of(
                "Filter(" + PRODUCTS + ", Not IsEmpty([Measures].[OnHand]))",
                "Generate(" + PRODUCTS + ", IIf(IsEmpty([Measures].[OnHand]), {}, {[Product].[Product].CurrentMember}))",
                "NonEmptyCrossJoin(" + PRODUCTS + ", {[Measures].[OnHand]})")) {
            var virtual = world.run("SELECT " + form + " ON 0 FROM [Both]");
            var base = world.run("SELECT " + form + " ON 0 FROM [Stock]");
            assertThatMdx(virtual).columns().hasSize(2);
            assertThatMdx(base).columns().hasSize(2);
        }
    }

    // ---- 002 a dimension the base cube does not know ------------------------------------------------------

    @Test
    void aForeignDimensionGivesTheTotalAtAllAndEmptyBelow(World world) {
        var byStore = world.run("SELECT {[Measures].[Sold], [Measures].[OnHand]} ON 0, {[Store].[Store].[All Store], [Store].[Store].[S1]} ON 1 FROM [Both]");
        assertThatMdx(byStore).cell(on("Store", "All Store"), on("Measures", "Sold")).hasValue(22);
        assertThatMdx(byStore).cell(on("Store", "S1"), on("Measures", "Sold")).isEmpty();
        assertThatMdx(byStore).cell(on("Store", "S1"), on("Measures", "OnHand")).hasValue(100);
        var crossed = world.run("SELECT {[Measures].[Sold]} ON 0, CrossJoin({[Product].[Product].[Tea]}, {[Store].[Store].[S1]}) ON 1 FROM [Both]");
        assertThatMdx(crossed).cell(on("Product", "Tea"), on("Store", "S1"), on("Measures", "Sold")).isEmpty();
        assertThatMdx(world.run("WITH MEMBER [Measures].[Twice] AS '[Measures].[Sold] * 2' SELECT {[Measures].[Twice]} ON 0, {[Store].[Store].[S1]} ON 1 FROM [Both]"))
                .cell(on("Store", "S1"), on("Measures", "Twice")).isEmpty();
        assertThatMdx(world.run("WITH MEMBER [Store].[Store].[Some] AS 'Aggregate({[Store].[Store].[S1], [Store].[Store].[S2]})' SELECT {[Measures].[Sold]} ON 0, {[Store].[Store].[Some]} ON 1 FROM [Both]"))
                .cell(on("Store", "Some"), on("Measures", "Sold")).isEmpty();
        assertThatMdx(world.run("WITH MEMBER [Store].[Store].[WithAll] AS 'Aggregate({[Store].[Store].[All Store], [Store].[Store].[S1]})' SELECT {[Measures].[Sold]} ON 0, {[Store].[Store].[WithAll]} ON 1 FROM [Both]"))
                .cell(on("Store", "WithAll"), on("Measures", "Sold")).hasValue(22);
        // NON EMPTY: a tuple stays with any measure's value, goes when only the foreign one stands there
        assertThatMdx(world.run("SELECT {[Measures].[Sold], [Measures].[OnHand]} ON 0, NON EMPTY [Store].[Store].[Store].Members ON 1 FROM [Both]")).rows().hasNames("S1", "S2");
        assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, NON EMPTY [Store].[Store].[Store].Members ON 1 FROM [Both]")).rows().isEmpty();
    }

    // ---- 003 a set slicer ------------------------------------------------------------------------------------

    @Test
    void aSetSlicerOverACommonHierarchyAggregatesAndOverAForeignOneEmpties(World world) {
        var common = world.run("SELECT {[Measures].[Sold], [Measures].[OnHand], [Measures].[Ratio]} ON 0 FROM [Both] WHERE {[Product].[Product].[Tea], [Product].[Product].[Mug]}");
        assertThatMdx(common).cell(on("Measures", "Sold")).hasValue(22);
        assertThatMdx(common).cell(on("Measures", "OnHand")).hasValue(130);
        assertThatMdx(common).cell(on("Measures", "Ratio")).hasNumberCloseTo(22.0 / 130, 1e-9);
        var foreign = world.run("SELECT {[Measures].[Sold], [Measures].[OnHand], [Measures].[Ratio]} ON 0 FROM [Both] WHERE {[Store].[Store].[S1], [Store].[Store].[S2]}");
        assertThatMdx(foreign).cell(on("Measures", "Sold")).isEmpty();
        assertThatMdx(foreign).cell(on("Measures", "OnHand")).hasValue(130);
        assertThatMdx(foreign).cell(on("Measures", "Ratio")).isEmpty();
        var partly = world.run("SELECT {[Measures].[Sold], [Measures].[OnHand]} ON 0 FROM [Both] WHERE {([Product].[Product].[Tea], [Store].[Store].[S1]), ([Product].[Product].[Mug], [Store].[Store].[S2])}");
        assertThatMdx(partly).cell(on("Measures", "OnHand")).hasValue(130);
        assertThatMdx(partly).cell(on("Measures", "Sold")).isEmpty();
    }

    // ---- 004 a hierarchy without All that only one base cube has ------------------------------------------------

    @Test
    void aNoAllHierarchyOfTheOtherCubeShowsTheTotalAtItsDefaultMember() {
        var catalog = Olap.catalog("Two")
                .dimension("D1", d -> d.hierarchy(h -> h.noAllMember().level("L").defaultMember("[D1].[D1].[B]")))
                .dimension("D2", d -> d.hierarchy(h -> h.noAllMember().level("L")))
                .cube("C1", c -> c.dimension("D1").measure("M1"))
                .cube("C2", c -> c.dimension("D2").measure("M2"))
                .virtualCube("V", v -> v.cube("C1", false).cube("C2", false).dimension("D1").dimension("D2").measure("c1", "m1").measure("C2", "M2"))
                .build();
        try (World two = World.of(catalog, store -> store
                .fact("C1").at("D1", "A").value("M1", 42).add().fact("C1").at("D1", "B").value("M1", 21).add()
                .fact("C2").at("D2", "A").value("M2", 9).add().fact("C2").at("D2", "B").value("M2", 7).add())) {
            var result = two.run("SELECT {[Measures].[M1], [Measures].[M2]} ON 0, [D1].[D1].[L].Members ON 1 FROM [v]");

            // the default member of D1 is B, as described; D2 has no All either and stands at its own default A, so M2
            // shows its value there
            assertThatMdx(result).cell(on("D1", "B"), on("Measures", "M2")).hasValue(9);
            assertThatMdx(result).cell(on("D1", "A"), on("Measures", "M2")).isEmpty();
            assertThatMdx(result).cell(on("D1", "A"), on("Measures", "M1")).hasValue(42);
        }
    }

    /**
     * The same, with one shared dimension D used twice under other names: D1 by C1, D2 by C2. Each use has its own
     * hierarchy, level and members, and the default member the description sets (B) holds in both.
     */
    @Test
    void twoUsesOfOneDimensionEachHaveTheirOwnHierarchyAndDefault() {
        var catalog = Olap.catalog("Two")
                .dimension("D", d -> d.hierarchy(h -> h.noAllMember().level("L").defaultMember("[D].[D].[B]")))
                .cube("C1", c -> c.dimension("D1", "D").measure("M1"))
                .cube("C2", c -> c.dimension("D2", "D").measure("M2"))
                .virtualCube("V", v -> v.cube("C1", false).cube("C2", false).dimension("D1", "D").dimension("D2", "D").measure("C1", "M1").measure("C2", "M2"))
                .build();
        try (World two = World.of(catalog, store -> store
                .fact("C1").at("D1", "A").value("M1", 42).add().fact("C1").at("D1", "B").value("M1", 21).add()
                .fact("C2").at("D2", "A").value("M2", 9).add().fact("C2").at("D2", "B").value("M2", 7).add())) {
            var result = two.run("SELECT {[Measures].[M1], [Measures].[M2]} ON 0, [D1].[D].[L].Members ON 1 FROM [V]");
            assertThatMdx(result).rows().hasUniqueNames("[D1].[D].[A]", "[D1].[D].[B]");
            // M2 belongs to C2, which knows D2 and not D1: its total sits at D1's default B, A is empty; D2 stands
            // at its own default B, so the total is 7
            assertThatMdx(result).cell(on("D1", "B"), on("Measures", "M2")).hasValue(7);
            assertThatMdx(result).cell(on("D1", "A"), on("Measures", "M2")).isEmpty();
            assertThatMdx(result).cell(on("D1", "A"), on("Measures", "M1")).hasValue(42);
            // with two members of D2 on the axis M1 keeps its filter on D1: the default of D2 is a member of the
            // virtual cube, not of C2, whose hierarchy has the place of D1 there
            var both = two.run("SELECT {[Measures].[M1]} ON 0, {[D2].[D].[A], [D2].[D].[B]} ON 1 FROM [V]");
            assertThatMdx(both).cell(on("D2", "B"), on("Measures", "M1")).hasValue(21);
            assertThatMdx(both).cell(on("D2", "A"), on("Measures", "M1")).isEmpty();
            var other = two.run("SELECT {[Measures].[M1]} ON 0, [D2].[D].[L].Members ON 1 FROM [V]");
            assertThatMdx(other).rows().hasUniqueNames("[D2].[D].[A]", "[D2].[D].[B]");
            assertThatMdx(other).cell(on("D2", "B"), on("Measures", "M1")).hasValue(21);
            assertThatMdx(other).cell(on("D2", "A"), on("Measures", "M1")).isEmpty();
        }
    }

    // ---- 005 / 006 unrelated dimensions ignored, the switch ---------------------------------------------------------

    @Test
    void aUsageThatIgnoresUnrelatedDimensionsKeepsTheValueBelowThem() {
        var catalog = Olap.catalog("Shop")
                .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("Store")))
                .cube("Sales", c -> c.dimension("Product").measure("Sold"))
                .cube("Stock", c -> c.dimension("Product").dimension("Store").measure("OnHand"))
                .virtualCube("Both", v -> v.cube("Sales", true).cube("Stock", false).dimension("Product").dimension("Store").measure("Sales", "Sold").measure("Stock", "OnHand"))
                .build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").at("Product", "Tea").value("Sold", 10).add().fact("Sales").at("Product", "Mug").value("Sold", 7).add()
                .fact("Stock").at("Product", "Tea").at("Store", "S1").value("OnHand", 100).add())) {
            var result = world.run("SELECT {[Measures].[Sold]} ON 0, {[Store].[Store].[All Store], [Store].[Store].[S1]} ON 1 FROM [Both]");
            assertThatMdx(result).cell(on("Store", "S1"), on("Measures", "Sold")).hasValue(17);
            assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, CrossJoin({[Product].[Product].[Tea]}, {[Store].[Store].[S1]}) ON 1 FROM [Both]"))
                    .cell(on("Product", "Tea"), on("Store", "S1"), on("Measures", "Sold")).hasValue(10);
            assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0 FROM [Both] WHERE [Store].[Store].[S1]")).cell(on("Measures", "Sold")).hasValue(17);
            // Aggregate over a crossjoin of a related and the foreign hierarchy: the total, not a multiple
            assertThatMdx(world.run("WITH MEMBER [Product].[Product].[Agg] AS 'Aggregate(CrossJoin({[Product].[Product].[Tea], [Product].[Product].[Mug]}, {[Store].[Store].[S1], [Store].[Store].[All Store]}))' "
                    + "SELECT {[Measures].[Sold]} ON 0, {[Product].[Product].[Agg]} ON 1 FROM [Both]")).cell(on("Product", "Agg"), on("Measures", "Sold")).hasValue(17);
            // ValidMeasure in an aggregate member on the foreign hierarchy lifts only that one: Tea stays
            assertThatMdx(world.run("WITH MEMBER [Store].[Store].[AggS] AS 'Aggregate({[Store].[Store].[S1]})'"
                    + " MEMBER [Measures].[Valid] AS 'ValidMeasure([Measures].[Sold])'"
                    + " SELECT {[Measures].[Valid]} ON 0, CrossJoin({[Product].[Product].[Tea]}, {[Store].[Store].[AggS]}) ON 1 FROM [Both]"))
                    .cell(on("Product", "Tea"), on("Store", "AggS"), on("Measures", "Valid")).hasValue(10);
            // a quotient over aggregate members on both hierarchies works from the sums: 100 on hand over 17 sold
            assertThatMdx(world.run("WITH MEMBER [Product].[Product].[AggP] AS 'Aggregate({[Product].[Product].[Tea], [Product].[Product].[Mug]})'"
                    + " MEMBER [Store].[Store].[AggS] AS 'Aggregate({[Store].[Store].[S1]})'"
                    + " MEMBER [Measures].[Ratio] AS '[Measures].[OnHand] / ValidMeasure([Measures].[Sold])'"
                    + " SELECT {[Measures].[Ratio]} ON 0, CrossJoin({[Product].[Product].[AggP]}, {[Store].[Store].[AggS]}) ON 1 FROM [Both]"))
                    .cell(on("Product", "AggP"), on("Store", "AggS"), on("Measures", "Ratio")).hasValue(100.0 / 17);
            // over related hierarchies only, ValidMeasure and the bare measure give the same total
            var related = world.run("WITH MEMBER [Measures].[Valid] AS 'ValidMeasure([Measures].[Sold])'"
                    + " SELECT {[Measures].[Sold], [Measures].[Valid]} ON 0, {[Product].[Product].[Tea]} ON 1 FROM [Both]");
            assertThatMdx(related).cell(on("Product", "Tea"), on("Measures", "Sold")).hasValue(10);
            assertThatMdx(related).cell(on("Product", "Tea"), on("Measures", "Valid")).hasValue(10);
        }
    }

    /**
     * The foreign hierarchy has a default below its All member: ValidMeasure in an aggregate member on it still lifts
     * only that hierarchy and keeps the restriction to the related member, Tea 10.
     */
    @Test
    void aDefaultBelowAllOfTheForeignHierarchyDoesNotLoseTheRelatedMember() {
        var catalog = Olap.catalog("Shop")
                .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("Store").defaultMember("[Store].[Store].[S1]")))
                .cube("Sales", c -> c.dimension("Product").measure("Sold"))
                .cube("Stock", c -> c.dimension("Product").dimension("Store").measure("OnHand"))
                .virtualCube("Both", v -> v.cube("Sales", true).cube("Stock", false).dimension("Product").dimension("Store").measure("Sales", "Sold").measure("Stock", "OnHand"))
                .build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").at("Product", "Tea").value("Sold", 10).add().fact("Sales").at("Product", "Mug").value("Sold", 7).add()
                .fact("Stock").at("Product", "Tea").at("Store", "S1").value("OnHand", 100).add())) {
            assertThatMdx(world.run("WITH MEMBER [Store].[Store].[AggS] AS 'Aggregate({[Store].[Store].[S1]})'"
                    + " MEMBER [Measures].[Valid] AS 'ValidMeasure([Measures].[Sold])'"
                    + " SELECT {[Measures].[Valid]} ON 0, CrossJoin({[Product].[Product].[Tea]}, {[Store].[Store].[AggS]}) ON 1 FROM [Both]"))
                    .cell(on("Product", "Tea"), on("Store", "AggS"), on("Measures", "Valid")).hasValue(10);
            assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, {[Product].[Product].[Tea]} ON 1 FROM [Both]"))
                    .cell(on("Product", "Tea"), on("Measures", "Sold")).hasValue(10);
        }
    }

    // ---- 007 ValidMeasure in the virtual cube ---------------------------------------------------------------------------

    @Test
    void validMeasureLiftsTheForeignHierarchyToAll(World world) {
        var result = world.run("WITH MEMBER [Measures].[Valid] AS 'ValidMeasure([Measures].[Sold])' "
                + "SELECT {[Measures].[Sold], [Measures].[Valid]} ON 0, NON EMPTY [Store].[Store].[Store].Members ON 1 FROM [Both]");
        assertThatMdx(result).rows().hasNames("S1", "S2");
        assertThatMdx(result).cell(on("Store", "S1"), on("Measures", "Valid")).hasValue(22);
        assertThatMdx(result).cell(on("Store", "S1"), on("Measures", "Sold")).isEmpty();
        var crossed = world.run("WITH MEMBER [Measures].[Valid] AS 'ValidMeasure([Measures].[Sold])' "
                + "SELECT {[Measures].[Valid]} ON 0, NON EMPTY CrossJoin({[Product].[Product].[Tea]}, [Store].[Store].[Store].Members) ON 1 FROM [Both]");
        assertThatMdx(crossed).rows().hasSize(2);
        assertThatMdx(crossed).cell(on("Product", "Tea"), on("Store", "S2"), on("Measures", "Valid")).hasValue(15);
        var tupled = world.run("WITH MEMBER [Measures].[AtAll] AS '([Measures].[Sold], [Store].[Store].[All Store])' "
                + "SELECT {[Measures].[AtAll]} ON 0, NON EMPTY [Store].[Store].[Store].Members ON 1 FROM [Both]");
        assertThatMdx(tupled).rows().hasNames("S1", "S2");
        assertThatMdx(world.run("WITH MEMBER [Measures].[Valid] AS 'ValidMeasure([Measures].[Sold])' SELECT {[Measures].[Valid], [Measures].[Sold]} ON 0 FROM [Both] WHERE [Product].[Product].[Tea]"))
                .cell(on("Measures", "Valid")).hasValue(15);
    }

    // ---- 009 names, captions, order of the measures -------------------------------------------------------------------

    @Test
    void theMeasuresCarryTheirUsageNameAndTheBaseCaption(World world) {
        var renamed = world.run("SELECT {[Measures].[SoldPieces], [Measures].[OnHand]} ON 0 FROM [Renamed]");
        assertThatMdx(renamed).cell(on("Measures", "SoldPieces")).hasValue(22);
        assertThatMdx(renamed).columns().position(0).member("Measures").hasCaption("Sold");
        MdxAssert.that(world, "SELECT {[Measures].[Sold]} ON 0 FROM [Renamed]").fails().withMessageContaining("Sold");
        // Members lists the stored measures; AllMembers adds the calculated ones after them
        assertThatMdx(world.run("SELECT [Measures].Members ON 0 FROM [Both]")).columns().hasNames("Sold", "Units", "OnHand");
        var members = world.run("SELECT [Measures].AllMembers ON 0 FROM [Both]");
        assertThatMdx(members).columns().hasNames("Sold", "Units", "OnHand", "Ratio");
        Cube both = world.context().getCatalog().lookupCube("Both").orElseThrow();
        var def = (VirtualCubeDef) ((RuntimeCube) both).binding();
        Assertions.assertEquals(List.of("Sales", "Stock"), def.cubes().stream().map(c -> c.cube().name()).toList());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> def.measures().clear());
    }

    // ---- 010 the runtime element --------------------------------------------------------------------------------------------

    @Test
    void theVirtualCubeKnowsItsBaseCubesAndTheirForeignDimensions(World world) {
        var catalog = world.context().getCatalog();
        Cube both = catalog.lookupCube("Both").orElseThrow();
        Cube sales = catalog.lookupCube("Sales").orElseThrow();
        Cube stock = catalog.lookupCube("Stock").orElseThrow();
        // no class tells the cube over others apart: its groups read the facts of the cubes it draws on,
        // and some of its measures miss some of its dimensions; a cube of its own reads only its own
        Assertions.assertEquals(List.of("Sales", "Stock"), both.getMeasureGroups().stream()
                .map(g -> ((RuntimeMeasureGroup) g).originCube().getName()).toList());
        Assertions.assertTrue(both.hasMeasuresOfPartialReach());
        Assertions.assertEquals(List.of("Sales"), sales.getMeasureGroups().stream()
                .map(g -> ((RuntimeMeasureGroup) g).originCube().getName()).toList());
        Assertions.assertFalse(sales.hasMeasuresOfPartialReach());
        StoredMeasure sold = (StoredMeasure) both.getMeasures().stream().filter(m -> m.getName().equals("Sold")).findFirst().orElseThrow();
        Assertions.assertSame(sales, sold.getCube());
        StoredMeasure onHand = (StoredMeasure) both.getMeasures().stream().filter(m -> m.getName().equals("OnHand")).findFirst().orElseThrow();
        Assertions.assertSame(stock, onHand.getCube());
        // what a measure reaches is asked of the measure: Sold does not vary by Store, which only Stock has
        Assertions.assertEquals(List.of("Store"), both.getDimensions().stream()
                .filter(d -> !sold.varies(d)).map(Dimension::getName).toList());
        Assertions.assertTrue(stock.getDimensions().stream().allMatch(onHand::varies));
    }

    // ---- 011 the default measure --------------------------------------------------------------------------------------------

    @Test
    void withoutAMeasureTheDefaultMeasureOfTheVirtualCubeApplies(World world) {
        // without a declared default the first measure taken over, Sold, applies
        var result = world.run("SELECT [Store].[Store].[Store].Members ON 0, " + PRODUCTS + " ON 1 FROM [Both]");
        assertThatMdx(result).cell(on("Product", "Tea"), on("Store", "S1")).isEmpty();
        var plain = world.run("SELECT " + PRODUCTS + " ON 0 FROM [Both]");
        assertThatMdx(plain).cell(on("Product", "Tea")).hasValue(15);
        assertThatMdx(plain).cell(on("Product", "Pen")).isEmpty();
    }

    /**
     * The default measure of a virtual cube, stored, a formula taken over or one of its own, is what
     * a query without a measure reads; Tea sold 15 and holds 100, Mug sold 7 and holds 30.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource({ "OnHand, 100, 30", "onhand, 100, 30", "Doubled, 30, 14",
            "Ratio, 0.15, 0.2333" })
    void theDeclaredDefaultMeasureIsReadWhateverItIs(String measure, double tea, double mug) {
        try (World world = World.of(Olap.catalog("Shop")
                .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                .cube("Sales", c -> c.dimension("Product").measure("Sold")
                        .calculatedMember("Doubled", "[Measures].[Sold] * 2"))
                .cube("Stock", c -> c.dimension("Product").measure("OnHand"))
                .virtualCube("V", v -> v.cube("Sales", false).cube("Stock", false).dimension("Product")
                        .measure("Sales", "Sold").measure("Sales", "Doubled").measure("Stock", "OnHand")
                        .calculatedMember("Ratio", "[Measures].[Sold] / [Measures].[OnHand]")
                        .defaultMeasure(measure))
                .build(), store -> store
                        .fact("Sales").at("Product", "Tea").value("Sold", 15).add()
                        .fact("Sales").at("Product", "Mug").value("Sold", 7).add()
                        .fact("Stock").at("Product", "Tea").value("OnHand", 100).add()
                        .fact("Stock").at("Product", "Mug").value("OnHand", 30).add())) {
            var result = world.run("SELECT [Product].[Product].[Product].Members ON 0 FROM [V]");
            assertThatMdx(result).cell(on("Product", "Tea")).hasNumberCloseTo(tea, 1e-4);
            assertThatMdx(result).cell(on("Product", "Mug")).hasNumberCloseTo(mug, 1e-4);
            // the same as with the measure named in the slicer
            var named = world.run("SELECT [Product].[Product].[Product].Members ON 0 FROM [V] WHERE [Measures].[" + measure + "]");
            assertThatMdx(named).cell(on("Product", "Tea")).hasNumberCloseTo(tea, 1e-4);
        }
    }

    // ---- 013 the members of a level in the virtual cube ----------------------------------------------------------------------

    @Test
    void theMembersOfALevelAreReadOnceEachAlsoForALevelOnlyOneCubeKnows(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, [Store].[Store].[Store].Members ON 1 FROM [Both]")).rows().hasNames("S1", "S2");
        assertThatMdx(world.run("SELECT {[Measures].[OnHand]} ON 0, [Channel].[Channel].[Channel].Members ON 1 FROM [Both]")).rows().hasNames("Web", "Shop");
        assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, " + PRODUCTS + " ON 1 FROM [Both]")).rows().hasNames("Tea", "Mug", "Pen");
        var crossed = world.run("SELECT {[Measures].[OnHand]} ON 0, NonEmptyCrossJoin(" + PRODUCTS + ", [Store].[Store].[Store].Members) ON 1 FROM [Both]");
        assertThatMdx(crossed).rows().hasUniqueNames("[Product].[Product].[Tea] / [Store].[Store].[S1]", "[Product].[Product].[Mug] / [Store].[Store].[S2]");
        assertThatMdx(crossed).cell(on("Product", "Tea"), on("Store", "S1"), on("Measures", "OnHand")).hasValue(100);
    }


    /**
     * A calculated measure of a base cube taken over by the virtual cube shows the same value and format there as
     * in its own cube, under NON EMPTY over Generate(NonEmptyCrossJoin) too.
     */
    @Test
    void aCalculatedMeasureTakenOverFromABaseCubeShowsItsValueAndFormat() {
        try (World world = World.of(Olap.catalog("Shop")
                .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("Store")))
                .cube("Sales", c -> c.dimension("Product").measure("Sold").measure("Units")
                        .calculatedMember("PerUnit", "[Measures].[Sold] / [Measures].[Units]", m -> m.formatString("0.0")))
                .cube("Stock", c -> c.dimension("Product").dimension("Store").measure("OnHand"))
                // Sales knows no store: it ignores the unrelated dimension, so its formula reads at every store
                .virtualCube("Both", v -> v.cube("Sales", true).cube("Stock", false).dimension("Product").dimension("Store")
                        .measure("Sales", "PerUnit").measure("Stock", "OnHand"))
                .build(), store -> store
                        .fact("Sales").at("Product", "Tea").value("Sold", 10).value("Units", 4).add()
                        .fact("Sales").at("Product", "Mug").value("Sold", 9).value("Units", 3).add()
                        .fact("Stock").at("Product", "Tea").at("Store", "S1").value("OnHand", 100).add())) {
            for (String cube : List.of("Sales", "Both")) {
                assertThatMdx(world.run("SELECT {[Measures].[PerUnit]} ON 0 FROM [" + cube + "] WHERE [Product].[Product].[Tea]"))
                        .cell(on("Measures", "PerUnit")).hasValue(2.5).hasFormatString("0.0");
            }
            var nonEmpty = world.run("SELECT {[Measures].[PerUnit]} ON 0, NON EMPTY Generate("
                    + "NonEmptyCrossJoin([Product].[Product].[Product].Members, [Store].[Store].[Store].Members),"
                    + " {[Product].[Product].CurrentMember}) ON 1 FROM [Both]");
            // the formula reads at every store, so both products stay, each with its own value
            assertThatMdx(nonEmpty).rows().hasUniqueNames("[Product].[Product].[Tea]", "[Product].[Product].[Mug]");
            assertThatMdx(nonEmpty).cell(on("Product", "Tea"), on("Measures", "PerUnit")).hasValue(2.5);
            assertThatMdx(nonEmpty).cell(on("Product", "Mug"), on("Measures", "PerUnit")).hasValue(3.0);
        }
    }
}
