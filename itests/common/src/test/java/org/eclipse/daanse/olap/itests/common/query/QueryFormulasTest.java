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
import java.util.Arrays;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * WITH MEMBER and WITH SET: where a formula hangs, what it may be, the format it shows, the properties it
 * reads, and how it is written back and renamed.
 *
 * <pre>
 * Geo (All Geo) > Country > City: DE (Berlin 10, Jena 20), FR (Paris 40)
 * Time: Calendar (All) Year 2024 / Fiscal (All) FYear F24
 * Amount (format #,##0.00), Count (no format)
 * </pre>
 */
class QueryFormulasTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .dimension("Time", d -> d.hierarchy("Calendar", h -> h.allMember("All Calendar").level("Year"))
                            .hierarchy("Fiscal", h -> h.allMember("All Fiscal").level("FYear")))
                    .measure("Amount", m -> m.formatString("#,##0.00"))
                    .measure("Count"))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").atHierarchy("Time", "Calendar", 2024).atHierarchy("Time", "Fiscal", "F24").value("Amount", 10).value("Count", 1).add()
                .fact("Sales").at("Geo", "DE", "Jena").atHierarchy("Time", "Calendar", 2024).atHierarchy("Time", "Fiscal", "F24").value("Amount", 20).value("Count", 1).add()
                .fact("Sales").at("Geo", "FR", "Paris").atHierarchy("Time", "Calendar", 2024).atHierarchy("Time", "Fiscal", "F24").value("Amount", 40).value("Count", 1).add());
    }

    // ---- 001 where a calculated member hangs ---------------------------------------------------------------

    @Test
    void aCalculatedMemberHangsAtItsLastExistingParent() {
        try (World world = shop()) {
            var all = world.run("WITH MEMBER [Geo].[Geo].[All Geo].[Both] AS '[Geo].[Geo].[DE] + [Geo].[Geo].[FR]' "
                    + "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[All Geo].[Both]} ON 1 FROM [Sales]");
            assertThatMdx(all).cell(on("Geo", "Both"), on("Measures", "Amount")).hasValue(70);
            var inner = world.run("WITH MEMBER [Geo].[Geo].[DE].[East] AS '[Geo].[Geo].[DE].[Jena]' "
                    + "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE].[East]} ON 1 FROM [Sales]");
            assertThatMdx(inner).rows().hasUniqueNames("[Geo].[Geo].[DE].[East]");
            assertThatMdx(inner).cell(on("Geo", "East"), on("Measures", "Amount")).hasValue(20);
            var top = world.run("WITH MEMBER [Geo].[Geo].[Top] AS '1' SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[Top]} ON 1 FROM [Sales]");
            assertThatMdx(top).rows().hasUniqueNames("[Geo].[Geo].[Top]");
            var siblings = world.run("WITH MEMBER [Geo].[Geo].[All Geo].[Both] AS '1' "
                    + "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[All Geo].Children ON 1 FROM [Sales]");
            assertThatMdx(siblings).rows().hasNames("DE", "FR");
        }
    }

    // ---- 002 forbidden places ---------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "two hierarchies, none named ; WITH MEMBER [Time].[X] AS '1' SELECT {[Time].[X]} ON 0 FROM [Sales] ; Hierarchy for calculated member",
            "under a leaf                ; WITH MEMBER [Geo].[Geo].[DE].[Berlin].[X] AS '1' SELECT {[Measures].[Amount]} ON 0 FROM [Sales] ; X",
            "under a formula             ; WITH MEMBER [Geo].[Geo].[Y] AS '1' MEMBER [Geo].[Geo].[Y].[X] AS '1' SELECT {[Measures].[Amount]} ON 0 FROM [Sales] ; Y",
            "a compound set name         ; WITH SET [A].[B] AS '{[Geo].[Geo].[DE]}' SELECT [A].[B] ON 0 FROM [Sales] ; compound" })
    void aCalculatedMemberInAForbiddenPlaceFails(String place, String mdx, String said) {
        try (World world = shop()) {
            MdxAssert.that(world, mdx).fails().withMessageContaining(said);
        }
    }

    // ---- 003 a formula of the wrong kind ---------------------------------------------------------------------

    @Test
    void aMemberFormulaMustNotBeASetAndASetFormulaMustBeOne() {
        try (World world = shop()) {
            MdxAssert.that(world, "WITH MEMBER [Measures].[X] AS '{[Geo].[Geo].[DE], [Geo].[Geo].[FR]}' SELECT {[Measures].[X]} ON 0 FROM [Sales]")
                    .fails().withMessageContaining("set");
            var single = world.run("WITH SET [One] AS '[Geo].[Geo].[DE]' SELECT {[Measures].[Amount]} ON 0, [One] ON 1 FROM [Sales]");
            assertThatMdx(single).rows().hasUniqueNames("[Geo].[Geo].[DE]");   // a member is a set of one
            MdxAssert.that(world, "WITH SET [Num] AS '1 + 2' SELECT {[Measures].[Amount]} ON 0, [Num] ON 1 FROM [Sales]")
                    .fails().withMessageContaining("Num");
        }
    }

    // ---- 004 a named set as an object -----------------------------------------------------------------------------

    @Test
    void aNamedSetIsNamedInBracketsAndFollowsARename() {
        try (World world = shop()) {
            Query query = (Query) world.connection().parseStatement("WITH SET [Pair] AS '{[Geo].[Geo].[DE], [Geo].[Geo].[FR]}' "
                    + "SELECT {[Measures].[Amount]} ON 0, [Pair] ON 1 FROM [Sales]");
            Formula pair = query.getFormulas()[0];
            assertThat(pair.getNamedSet().getUniqueName()).isEqualTo("[Pair]");
            assertThat(pair.getNamedSet().getType().toString()).containsIgnoringCase("Set");
            pair.getNamedSet().setName("Couple");
            assertThat(pair.getNamedSet().getUniqueName()).isEqualTo("[Couple]");
            assertThat(pair.getNamedSet().lookupChild(null, null, null)).isNull();
        }
    }

    // ---- 005 / 006 the format of a formula ------------------------------------------------------------------

    @Test
    void aFormulaWithoutFormatTakesTheFormatOfTheFirstMeasureItNames() {
        try (World world = shop()) {
            var result = world.run("WITH MEMBER [Measures].[Half] AS '[Measures].[Amount] / 2' "
                    + "MEMBER [Measures].[Quarter] AS '[Measures].[Half] / 2' "
                    + "MEMBER [Measures].[Either] AS 'IIf([Measures].[Count] > 0, [Measures].[Amount], NULL)' "
                    + "MEMBER [Measures].[Second] AS '[Measures].[Count] + [Measures].[Amount]' "
                    + "MEMBER [Measures].[Early] AS '[Measures].[Late] * 1' MEMBER [Measures].[Late] AS '[Measures].[Amount] * 1' "
                    + "SELECT {[Measures].[Half], [Measures].[Quarter], [Measures].[Either], [Measures].[Second], [Measures].[Early]} ON 0 FROM [Sales]");
            assertThatMdx(result).cell(on("Measures", "Half")).isFormattedAs("35.00");
            assertThatMdx(result).cell(on("Measures", "Quarter")).isFormattedAs("17.50");
            // Count has the empty, general format and is named first, in the condition: its format wins
            assertThatMdx(result).cell(on("Measures", "Either")).isFormattedAs("70");
            assertThatMdx(result).cell(on("Measures", "Second")).isFormattedAs("73");
            assertThatMdx(result).cell(on("Measures", "Early")).isFormattedAs("70.00");
        }
    }

    @Test
    void aFormatStringThatIsAnExpressionIsEvaluatedPerCell() {
        try (World world = shop()) {
            var result = world.run("WITH MEMBER [Measures].[Flag] AS '[Measures].[Amount]', "
                    + "FORMAT_STRING = IIf([Measures].[Amount] > 15, '\\H\\i #', '\\L\\o #') "
                    + "SELECT {[Measures].[Flag]} ON 0, [Geo].[Geo].[City].Members ON 1 FROM [Sales]");
            assertThatMdx(result).cell(on("Geo", "Berlin"), on("Measures", "Flag")).isFormattedAs("Lo 10");
            assertThatMdx(result).cell(on("Geo", "Jena"), on("Measures", "Flag")).isFormattedAs("Hi 20");
        }
    }

    // ---- 008 case ---------------------------------------------------------------------------------------------

    @Test
    void aDefinitionInOtherCaseIsFoundAndShownAsDefined() {
        try (World world = shop()) {
            var result = world.run("WITH MEMBER [measures].[Twice] AS '[measures].[amount] * 2', solve_order = 3, format_string = '0' "
                    + "SELECT {[Measures].[twice]} ON 0 FROM [Sales]");
            assertThatMdx(result).columns().hasNames("Twice");
            assertThatMdx(result).cell(on("Measures", "Twice")).isFormattedAs("140");
        }
    }

    // ---- 009 properties of a formula -------------------------------------------------------------------------

    @ParameterizedTest(name = "VISIBLE = {0}")
    @CsvSource(quoteCharacter = '"', value = { "0", "0.0", "0.00", "'false'" })
    void aZeroOrFalseVisibleHidesTheMember(String visible) {
        try (World world = shop()) {
            Query query = (Query) world.connection().parseStatement("WITH MEMBER [Measures].[Hidden] AS '1', VISIBLE = " + visible
                    + ", SOLVE_ORDER = -2 SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
            Member hidden = query.getFormulas()[0].getMdxMember();
            assertThat(hidden.getPropertyValue("$visible")).isEqualTo(Boolean.FALSE);
            assertThat(hidden.getSolveOrder()).isEqualTo(-2);
        }
    }

    /**
     * A hidden formula is in no member list -- neither the calculated members added to a set nor all members of the
     * measures -- and still answers by name, as Analysis Services answers.
     */
    @Test
    void aHiddenFormulaIsInNoMemberList() {
        try (World world = shop()) {
            String with = "WITH MEMBER [Measures].[Shown] AS 1, VISIBLE = 1 MEMBER [Measures].[Hidden] AS 2,"
                    + " VISIBLE = 0.00";
            assertThatMdx(world.run(with + " SELECT AddCalculatedMembers({[Measures].[Amount]}) ON 0 FROM [Sales]"))
                    .columns().hasNames("Amount", "Shown");
            assertThatMdx(world.run(with + " SELECT [Measures].AllMembers ON 0 FROM [Sales]")).columns()
                    .hasNames("Amount", "Count", "Shown");
            assertThatMdx(world.run(with + " SELECT {[Measures].[Hidden]} ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Hidden")).hasValue(2);
        }
    }

    // ---- 010 written back and renamed -------------------------------------------------------------------------

    @Test
    void aFormulaIsWrittenBackWithItsPropertiesAndRenamesItsLastNamePart() {
        try (World world = shop()) {
            Query query = (Query) world.connection().parseStatement("WITH MEMBER [Measures].[Twice] AS '[Measures].[Amount] * 2', FORMAT_STRING = '0' "
                    + "SET [Pair] AS '{[Geo].[Geo].[DE]}' SELECT {[Measures].[Twice]} ON 0 FROM [Sales]");
            StringWriter text = new StringWriter();
            query.getFormulas()[0].unparse(new PrintWriter(text));
            assertThat(text.toString()).containsIgnoringCase("member [Measures].[Twice] as").contains("FORMAT_STRING");
            query.getFormulas()[1].rename("Couple");
            assertThat(query.getFormulas()[1].getIdentifier().toString()).contains("Couple");
            assertThat(query.getFormulas()[1].getNamedSet().getUniqueName()).isEqualTo("[Couple]");
        }
    }

    // ---- 011 no calculated formula ------------------------------------------------------------------------------

    @Test
    void thereIsNoCalculatedFormulaAnyMore() {
        assertThat(Arrays.stream(QueryComponent.class.getPermittedSubclasses())
                .map(Class::getSimpleName)).doesNotContain("CalculatedFormula");
    }
}
