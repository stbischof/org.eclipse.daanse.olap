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
package org.eclipse.daanse.olap.itests.common.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.query.component.AxisOrdinal;
import org.eclipse.daanse.olap.api.query.component.Id;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.result.SubtotalVisibility;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.query.component.QueryAxisImpl;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The axes of a query: their order, their number, what may stand on them and on the slicer.
 *
 * <pre>
 * Product (All): Tea, Mug    Store (All): S1, S2    Time: Calendar (All) 2024 / Fiscal (All) F24
 * D3..D6 (All): one member X each                    Amount: Tea/S1 10, Mug/S2 7
 * </pre>
 */
class QueryAxesTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                    .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("Store")))
                    .dimension("Time", d -> d.hierarchy("Calendar", h -> h.allMember("All Calendar").level("Year"))
                            .hierarchy("Fiscal", h -> h.allMember("All Fiscal").level("FYear")))
                    .dimension("D3", d -> d.hierarchy(h -> h.allMember("All D3").level("L")))
                    .dimension("D4", d -> d.hierarchy(h -> h.allMember("All D4").level("L")))
                    .dimension("D5", d -> d.hierarchy(h -> h.allMember("All D5").level("L")))
                    .dimension("D6", d -> d.hierarchy(h -> h.allMember("All D6").level("L")))
                    .measure("Amount").measure("Units"))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Product", "Tea").at("Store", "S1").atHierarchy("Time", "Calendar", 2024).atHierarchy("Time", "Fiscal", "F24")
                        .at("D3", "X").at("D4", "X").at("D5", "X").at("D6", "X").value("Amount", 10).value("Units", 1).add()
                .fact("Sales").at("Product", "Mug").at("Store", "S2").atHierarchy("Time", "Calendar", 2024).atHierarchy("Time", "Fiscal", "F24")
                        .at("D3", "X").at("D4", "X").at("D5", "X").at("D6", "X").value("Amount", 7).value("Units", 2).add());
    }

    static List<Object> values(QueryOutcome outcome) {
        return outcome.view().orElseThrow().cells().stream().map(c -> c.isEmpty() ? (Object) "-" : c.value()).toList();
    }

    // ---- 001 axis 1 before axis 0 ---------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "a plain set          ; {[Product].[Product].[Tea], [Product].[Product].[Mug]} ; {[Measures].[Amount]}",
            "a crossjoin          ; CrossJoin({[Measures].[Amount], [Measures].[Units]}, {[Store].[Store].[S1]}) ; {[Product].[Product].[Tea]}",
            "a hierarchy unbraced ; [Product].[Product].Members ; {[Measures].[Amount]}" })
    void axisOneWrittenFirstGivesTheGridOfTheNaturalOrder(String form, String rows, String columns) {
        try (World world = shop()) {
            var swapped = world.run("SELECT " + rows + " ON 1, " + columns + " ON 0 FROM [Sales]");
            var natural = world.run("SELECT " + columns + " ON 0, " + rows + " ON 1 FROM [Sales]");
            assertThat(swapped.view().orElseThrow().axis(0).orElseThrow().uniqueNames())
                    .isEqualTo(natural.view().orElseThrow().axis(0).orElseThrow().uniqueNames());
            assertThat(values(swapped)).isEqualTo(values(natural));
        }
    }

    // ---- 002 seven axes ------------------------------------------------------------------------------------

    @Test
    void sevenAxesNamedInThreeWaysComeInTheirOrder() {
        try (World world = shop()) {
            String mdx = "SELECT {[Measures].[Amount]} ON COLUMNS, {[Product].[Product].[Tea]} ON ROWS, {[Store].[Store].[S1]} ON PAGES, "
                    + "{[D3].[D3].[X]} ON 3, {[D4].[D4].[X]} ON AXIS(4), {[D6].[D6].[X]} ON AXIS(6), {[D5].[D5].[X]} ON AXIS(5) FROM [Sales]";
            var connection = world.connection();
            Query query = (Query) connection.parseStatement(mdx);
            assertThat(query.getAxes()).hasSize(7);
            assertThat(query.getAxes()[5].getAxisOrdinal().logicalOrdinal()).isEqualTo(5);
            Hierarchy[] onFive = query.getMdxHierarchiesOnAxis(AxisOrdinal.StandardAxisOrdinal.forLogicalOrdinal(5));
            assertThat(onFive[0].getUniqueName()).isEqualTo("[D5].[D5]");
            assertThat(connection.execute(query).getAxes()).hasSize(7);
        }
    }

    // ---- 003 invalid axis numbers -----------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "a gap             ; SELECT {[Measures].[Amount]} ON 1, {[Store].[Store].[S1]} ON 2 FROM [Sales] ; COLUMNS",
            "a duplicate       ; SELECT {[Measures].[Amount]} ON 0, {[Store].[Store].[S1]} ON 0 FROM [Sales] ; Duplicate axis name",
            "AXES              ; SELECT {[Measures].[Amount]} ON AXES(0) FROM [Sales] ; AXES",
            "a sum             ; SELECT {[Measures].[Amount]} ON (0 + 1) FROM [Sales] ; (",
            "a decimal         ; SELECT {[Measures].[Amount]} ON 0.4 FROM [Sales] ; 0.4" })
    void invalidAxisNumbersFailBeforeEvaluation(String form, String mdx, String said) {
        try (World world = shop()) {
            MdxAssert.that(world, mdx).fails().withMessageContaining(said);
        }
    }

    // ---- 004 a single element on an axis ---------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "a member    ; [Product].[Product].[Tea] ; [Product].[Product].[Tea]",
            "a tuple     ; ([Product].[Product].[Tea], [Store].[Store].[S1]) ; [Product].[Product].[Tea] / [Store].[Store].[S1]",
            "a hierarchy ; [Store].[Store] ; [Store].[Store].[All Store]",
            "a dimension ; [Store] ; [Store].[Store].[All Store]" })
    void aSingleElementOnAnAxisIsASetOfOne(String form, String axis, String expected) {
        try (World world = shop()) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, " + axis + " ON 1 FROM [Sales]")).rows().hasUniqueNames(expected);
        }
    }

    @Test
    void aNumberOnAnAxisIsNoSet() {
        try (World world = shop()) {
            MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0, 1 + 2 ON 1 FROM [Sales]").fails().withMessageContaining("set");
        }
    }

    // ---- 006 fewer axes ---------------------------------------------------------------------------------------

    @Test
    void fewerAxesGiveTheTotalTheSlicerCellOrTheDefault() {
        try (World world = shop()) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]")).cell(on("Measures", "Amount")).hasValue(17);
            var sliced = world.run("SELECT FROM [Sales] WHERE ([Measures].[Units], [Product].[Product].[Mug], [Store].[Store].[S2])");
            assertThat(values(sliced)).containsExactly(2.0);
            assertThat(values(world.run("WITH SET [Unused] AS '{[Product].[Product].[Tea]}' SELECT FROM [Sales]"))).containsExactly(17.0);
        }
    }

    // ---- 007 the slicer ---------------------------------------------------------------------------------------

    @Test
    void aSlicerThatIsNoSetBecomesATuple() {
        try (World world = shop()) {
            var hierarchy = world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Store].[Store]");
            assertThat(hierarchy.view().orElseThrow().slicer().uniqueNames()).containsExactly("[Store].[Store].[All Store]");
            var three = world.run("SELECT FROM [Sales] WHERE ([Measures].[Units], [Product].[Product].[Mug], [Store].[Store].[S2])");
            assertThat(three.view().orElseThrow().slicer().uniqueNames())
                    .containsExactly("[Measures].[Units] / [Product].[Product].[Mug] / [Store].[Store].[S2]");
        }
    }

    // ---- 008 empty axes -------------------------------------------------------------------------------------

    @Test
    void twoEmptyAxesRunWithoutAnyCell() {
        try (World world = shop()) {
            for (String mdx : List.of("SELECT {} ON 0, {} ON 1 FROM [Sales]",
                    "SELECT Filter({[Measures].[Amount]}, 1 = 0) ON 0, Filter([Product].[Product].Members, 1 = 0) ON 1 FROM [Sales]")) {
                var view = world.run(mdx).view().orElseThrow();
                assertThat(view.axis(0).orElseThrow().size()).isZero();
                assertThat(view.axis(1).orElseThrow().size()).isZero();
                assertThat(view.cells()).isEmpty();
            }
        }
    }

    // ---- 009 one hierarchy on two axes ------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "directly       ; SELECT {[Store].[Store].[S1]} ON 0, {[Store].[Store].[S2]} ON 1 FROM [Sales]",
            "in a crossjoin ; SELECT CrossJoin({[Measures].[Amount]}, {[Store].[Store].[S1]}) ON 0, {[Store].[Store].[S2]} ON 1 FROM [Sales]",
            "in the slicer  ; SELECT {[Store].[Store].[S1]} ON 0 FROM [Sales] WHERE [Store].[Store].[S2]" })
    void oneHierarchyOnTwoIndependentAxesFails(String form, String mdx) {
        try (World world = shop()) {
            MdxAssert.that(world, mdx).fails().withMessageContaining("Store");
        }
    }

    @Test
    void twoHierarchiesOfOneDimensionMayStandOnTwoAxes() {
        try (World world = shop()) {
            var result = world.run("SELECT {[Time].[Calendar].[2024]} ON 0, {[Time].[Fiscal].[F24]} ON 1 FROM [Sales]");
            assertThatMdx(result).cell(on("Calendar", "2024"), on("Fiscal", "F24")).hasValue(17);
        }
    }

    // ---- 010 DIMENSION PROPERTIES ----------------------------------------------------------------------------

    @Test
    void dimensionPropertiesStayOnTheAxisAndLeaveTheCellsAlone() {
        try (World world = shop()) {
            var plain = world.run("SELECT {[Measures].[Amount]} ON 0, [Product].[Product].[Product].Members ON 1 FROM [Sales]");
            var named = world.run("SELECT {[Measures].[Amount]} ON 0, [Product].[Product].[Product].Members "
                    + "DIMENSION PROPERTIES MEMBER_CAPTION, [Product].[Product].[Product].[Nowhere] ON 1 FROM [Sales]");
            assertThat(named.failure()).as("an unknown property is no error").isEmpty();
            assertThat(values(named)).isEqualTo(values(plain));
            Query query = (Query) world.connection().parseStatement("SELECT {[Measures].[Amount]} ON 0, [Product].[Product].[Product].Members "
                    + "DIMENSION PROPERTIES MEMBER_CAPTION, PARENT_UNIQUE_NAME ON 1 FROM [Sales]");
            assertThat(Arrays.stream(query.getAxes()[1].getDimensionProperties()).map(Object::toString).toList())
                    .containsExactly("MEMBER_CAPTION", "PARENT_UNIQUE_NAME");
        }
    }

    // ---- 011 the axis object -----------------------------------------------------------------------------------

    @Test
    void anAxisRefusesNullsAndWritesItselfBack() {
        assertThatThrownBy(() -> new QueryAxisImpl(false, null, null,
                SubtotalVisibility.Undefined, new Id[0]))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("axisOrdinal");
        try (World world = shop()) {
            Query query = (Query) world.connection().parseStatement("SELECT {[Measures].[Amount]} ON 0, NON EMPTY [Product].[Product].[Product].Members "
                    + "DIMENSION PROPERTIES MEMBER_CAPTION ON 1 FROM [Sales]");
            StringWriter text = new StringWriter();
            query.getAxes()[1].unparse(new PrintWriter(text));
            assertThat(text.toString()).startsWith("NON EMPTY ").contains("DIMENSION PROPERTIES MEMBER_CAPTION").endsWith("ON ROWS");
        }
    }

    // ---- 012 axis ordinals -------------------------------------------------------------------------------------

    @Test
    void logicalOrdinalsGiveTheNamedAxesAndOneObjectPerHigherAxis() {
        List<String> named = List.of(-2, -1, 0, 1, 2, 3, 4).stream()
                .map(n -> AxisOrdinal.StandardAxisOrdinal.forLogicalOrdinal(n).name()).toList();
        assertThat(named).containsExactly("NONE", "SLICER", "COLUMNS", "ROWS", "PAGES", "CHAPTERS", "SECTIONS");
        AxisOrdinal five = AxisOrdinal.StandardAxisOrdinal.forLogicalOrdinal(5);
        assertThat(five.isFilter()).isFalse();
        assertThat(five.name()).isEqualTo("AXIS(5)");
        assertThat(AxisOrdinal.StandardAxisOrdinal.forLogicalOrdinal(5)).isSameAs(five);
        assertThatThrownBy(() -> AxisOrdinal.StandardAxisOrdinal.forLogicalOrdinal(-3)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("-3");
    }
}
