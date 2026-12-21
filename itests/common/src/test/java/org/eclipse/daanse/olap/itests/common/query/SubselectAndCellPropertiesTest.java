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
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Subselects (FROM (SELECT ...)), the text a query writes back, and the properties a cell answers.
 *
 * <pre>
 * Geo (All Geo) > Country > City: DE (Berlin 10, Jena 20), FR (Paris 40)     Channel (All): Web, Shop
 * Sales: Amount (format #,##0.00), facts at City x Channel: Berlin/Web 10, Jena/Shop 20, Paris/Web 40
 * </pre>
 */
class SubselectAndCellPropertiesTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .dimension("Channel", d -> d.hierarchy(h -> h.allMember("All Channel").level("Channel")))
                    .measure("Amount", m -> m.formatString("#,##0.00")))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").at("Channel", "Web").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Jena").at("Channel", "Shop").value("Amount", 20).add()
                .fact("Sales").at("Geo", "FR", "Paris").at("Channel", "Web").value("Amount", 40).add());
    }

    static List<String> rows(World world, String mdx) {
        return world.run(mdx).view().orElseThrow().axis(1).orElseThrow().uniqueNames();
    }

    // ---- subselect ------------------------------------------------------------------------------------------

    @Test
    void aSubselectRestrictsItsHierarchyAndLeavesTheOthersWhole() {
        try (World world = shop()) {
            String from = " FROM (SELECT {[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[FR].[Paris]} ON 0 FROM [Sales])";
            assertThat(rows(world, "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1" + from))
                    .containsExactly("[Geo].[Geo].[DE].[Berlin]", "[Geo].[Geo].[FR].[Paris]");
            assertThat(rows(world, "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[DE].Children ON 1" + from))
                    .containsExactly("[Geo].[Geo].[DE].[Berlin]");
            assertThat(rows(world, "SELECT {[Measures].[Amount]} ON 0, [Channel].[Channel].[Channel].Members ON 1" + from))
                    .containsExactly("[Channel].[Channel].[Web]", "[Channel].[Channel].[Shop]");
        }
    }

    @Test
    void theTotalsAboveARestrictedHierarchyAreVisualTotals() {
        try (World world = shop()) {
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[All Geo], [Geo].[Geo].[DE]} ON 1 "
                    + "FROM (SELECT {[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[FR].[Paris]} ON 0 FROM [Sales])");
            assertThatMdx(result).cell(on("Geo", "All Geo"), on("Measures", "Amount")).hasValue(50);
            assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "Amount")).hasValue(10);
        }
    }

    @Test
    void theWhereOfASubselectRestrictsButIsNotTheOuterSlicer() {
        try (World world = shop()) {
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, [Channel].[Channel].[Channel].Members ON 1 "
                    + "FROM (SELECT {[Geo].[Geo].[DE]} ON 0 FROM [Sales] WHERE [Channel].[Channel].[Web])");
            assertThat(result.view().orElseThrow().axis(1).orElseThrow().uniqueNames()).containsExactly("[Channel].[Channel].[Web]");
            assertThatMdx(result).cell(on("Channel", "Web"), on("Measures", "Amount")).hasValue(10);
        }
    }

    @Test
    void nestedSubselectsMeetInTheIntersection() {
        try (World world = shop()) {
            var nested = world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM "
                    + "(SELECT {[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[DE].[Jena]} ON 0 FROM "
                    + "(SELECT {[Geo].[Geo].[DE].[Jena], [Geo].[Geo].[FR].[Paris]} ON 0 FROM [Sales]))");
            assertThatMdx(nested).succeeded().rows().hasUniqueNames("[Geo].[Geo].[DE].[Jena]");
        }
    }

    @Test
    void aSubselectIsWrittenBackAndParsesToTheSameText() {
        try (World world = shop()) {
            Connection connection = world.connection();
            Query query = (Query) connection.parseStatement("SELECT {[Measures].[Amount]} ON 0 "
                    + "FROM (SELECT {[Geo].[Geo].[DE]} ON 0 FROM [Sales] WHERE [Channel].[Channel].[Web])");
            String once = unparse(query);
            assertThat(once.replaceAll("\\s", "")).containsIgnoringCase("from(select").containsIgnoringCase("where");
            assertThat(unparse((Query) connection.parseStatement(once))).isEqualTo(once);
        }
    }

    static String unparse(Query query) {
        StringWriter text = new StringWriter();
        query.unparse(new PrintWriter(text));
        return text.toString();
    }

    // ---- cell properties -------------------------------------------------------------------------------------

    @Test
    void theNamedCellPropertiesAreThereInAnyCaseAndTheOthersAreNot() {
        try (World world = shop()) {
            Connection connection = world.connection();
            Query named = (Query) connection.parseStatement("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] CELL PROPERTIES VALUE, FORMATTED_VALUE");
            assertThat(named.hasCellProperty("value")).isTrue();
            assertThat(named.hasCellProperty("Formatted_Value")).isTrue();
            assertThat(named.hasCellProperty("FORE_COLOR")).isFalse();
            Query bracketed = (Query) connection.parseStatement(
                    "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] CELL PROPERTIES [FORMATTED_VALUE], [Value]");
            assertThat(bracketed.hasCellProperty("FORMATTED_VALUE")).as("a bracketed name").isTrue();
            assertThat(bracketed.hasCellProperty("value")).isTrue();
            Query none = (Query) connection.parseStatement("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
            assertThat(none.getCellProperties()).isEmpty();
        }
    }

    @Test
    void aCellAnswersTheStandardProperties() {
        try (World world = shop()) {
            Connection connection = world.connection();
            Result result = connection.execute((Query) connection.parseStatement(
                    "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]"));
            Cell fr = result.getCell(new int[] { 0, 1 });
            assertThat(fr.getPropertyValue("CELL_ORDINAL")).isEqualTo(1);
            assertThat(((Number) fr.getPropertyValue("VALUE")).doubleValue()).isEqualTo(40.0);
            assertThat(fr.getPropertyValue("FORMATTED_VALUE")).isEqualTo("40.00");
            assertThat(fr.getPropertyValue("FORMAT_STRING")).isEqualTo("#,##0.00");
            assertThat(fr.getPropertyValue("FORMAT")).isEqualTo("#,##0.00");
        }
    }

    @Test
    void colorSectionsOfAFormatComeOutAsCellProperties() {
        try (World world = shop()) {
            Connection connection = world.connection();
            Result result = connection.execute((Query) connection.parseStatement(
                    "WITH MEMBER [Measures].[Painted] AS '[Measures].[Amount]', "
                            + "FORMAT_STRING = '#,##0;BACK_COLOR=255;FORE_COLOR=65280' "
                            + "SELECT {[Measures].[Painted]} ON 0 FROM [Sales] CELL PROPERTIES VALUE, FORMATTED_VALUE, BACK_COLOR, FORE_COLOR"));
            Cell cell = result.getCell(new int[] { 0 });
            assertThat(String.valueOf(cell.getPropertyValue("BACK_COLOR"))).isEqualTo("255");
            assertThat(String.valueOf(cell.getPropertyValue("FORE_COLOR"))).isEqualTo("65280");
            assertThat(cell.getFormattedValue()).isEqualTo("70");
        }
    }

    @Test
    void aDynamicFormatIsWorkedOutPerCellAndLeavesTheNextCellAlone() {
        try (World world = shop()) {
            Connection connection = world.connection();
            Result result = connection.execute((Query) connection.parseStatement(
                    "WITH MEMBER [Measures].[Flag] AS '[Measures].[Amount]', "
                            + "FORMAT_STRING = IIf([Measures].[Amount] > 15, '#,##0.0', '#') "
                            + "SELECT {[Measures].[Flag]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]"));
            assertThat(result.getCell(new int[] { 0, 0 }).getPropertyValue("FORMAT_STRING")).isEqualTo("#");
            assertThat(result.getCell(new int[] { 0, 1 }).getPropertyValue("FORMAT_STRING")).isEqualTo("#,##0.0");
            assertThat(result.getCell(new int[] { 0, 0 }).getPropertyValue("FORMAT_STRING")).isEqualTo("#");
        }
    }

}
