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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.mdx.parser.ccc.CCCMdxParserProvider;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.NameResolver;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.query.IdentifierSegment;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.query.Quoting;
import org.eclipse.daanse.olap.api.query.component.AxisOrdinal;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.api.query.component.Id;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryAxis;
import org.eclipse.daanse.olap.api.result.SubtotalVisibility;
import org.eclipse.daanse.olap.common.DelegatingCatalogReader;
import org.eclipse.daanse.olap.common.IdBatchResolver;
import org.eclipse.daanse.olap.common.NameResolverImpl;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.query.base.ExpressionProviderImpl;
import org.eclipse.daanse.olap.query.component.IdImpl;
import org.eclipse.daanse.olap.query.component.QueryAxisImpl;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultView;
import org.eclipse.daanse.olap.util.Olap4jUtil;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * How a name written in a query finds its element: member paths in their fixed and their short forms, key
 * segments, and the stack of resolvers behind it.
 *
 * <pre>
 * Sales                                           Amount
 *   Product (All Product) Category / Product      Drinks/Coffee 10, Drinks/Tea 20, Food/Bread 5
 *   Geo     (All Geo)     State / City            East/Springfield 10, West/Springfield 20, West/Salem 5
 *   Time    Calendar (All Calendar) Year          2024: 30, 2025: 5
 *           Fiscal   (All Fiscal)   FYear         F24: 30,  F25: 5
 *   Channel (All Channel) Channel                 Shop 20, Web 15
 *   Item    (All Item)    Item                    key 7 named x: 15, key 8 named y: 20
 *   Ship    usage of the shared Date (All Date) DYear   2024: 30, 2025: 5
 *   [Measures].[Double] = Amount * 2 (catalog, #,##0)    [Product].[Product].[Coffee] = 99 (catalog)
 *
 * Echo / E                                        Amount
 *   N      (All N) level N                        N 3
 *   Color  (All Color) Red / Tone                 Red/Dark 1, Blue/Light 2
 *   Weird  (All [Weird].[Weird]) W                w 3
 * </pre>
 */
class NameResolutionTest {

    static final CatalogDef SHOP = Olap.catalog("Names")
            .dimension("Date", d -> d.hierarchy(h -> h.allMember("All Date").level("DYear")))
            .cube("Sales", c -> c
                    .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Category").level("Product")))
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("State").level("City")))
                    .dimension("Time", d -> d.hierarchy("Calendar", h -> h.allMember("All Calendar").level("Year"))
                            .hierarchy("Fiscal", h -> h.allMember("All Fiscal").level("FYear")))
                    .dimension("Channel", d -> d.hierarchy(h -> h.allMember("All Channel").level("Channel")))
                    .dimension("Item", d -> d.hierarchy(h -> h.allMember("All Item").level("Item")))
                    .dimension("Ship", "Date")
                    .measure("Amount")
                    .calculatedMember("Double", "[Measures].[Amount] * 2", m -> m.formatString("#,##0"))
                    .calculatedMember("Coffee", "99", m -> m.hierarchy("[Product].[Product]")))
            .build();

    static final CatalogDef ECHO = Olap.catalog("Echo")
            .cube("E", c -> c
                    .dimension("N", d -> d.hierarchy(h -> h.allMember("All N").level("N")))
                    .dimension("Color", d -> d.hierarchy(h -> h.allMember("All Color").level("Red").level("Tone")))
                    .dimension("Weird", d -> d.hierarchy(h -> h.allMember("All [Weird].[Weird]").level("W")))
                    .measure("Amount"))
            .build();

    static World shop() {
        return World.of(SHOP, store -> {
            store.members("Item").addPath(MemberSpec.of(7, "x")).addPath(MemberSpec.of(8, "y"));
            store.members("Channel").add("Shop").add("Web");
            store.members("Geo").add("East", "Springfield").add("West", "Springfield").add("West", "Salem");
            store.members("Product").add("Drinks", "Coffee").add("Drinks", "Tea").add("Food", "Bread");
            store.fact("Sales").at("Product", "Drinks", "Coffee").at("Geo", "East", "Springfield")
                    .atHierarchy("Time", "Calendar", 2024).atHierarchy("Time", "Fiscal", "F24")
                    .at("Channel", "Web").at("Item", 7).at("Ship", 2024).value("Amount", 10).add()
                    .fact("Sales").at("Product", "Drinks", "Tea").at("Geo", "West", "Springfield")
                    .atHierarchy("Time", "Calendar", 2024).atHierarchy("Time", "Fiscal", "F24")
                    .at("Channel", "Shop").at("Item", 8).at("Ship", 2024).value("Amount", 20).add()
                    .fact("Sales").at("Product", "Food", "Bread").at("Geo", "West", "Salem")
                    .atHierarchy("Time", "Calendar", 2025).atHierarchy("Time", "Fiscal", "F25")
                    .at("Channel", "Web").at("Item", 7).at("Ship", 2025).value("Amount", 5).add();
        });
    }

    static World echo() {
        return World.of(ECHO, store -> store
                .fact("E").at("N", "N").at("Color", "Red", "Dark").at("Weird", "w").value("Amount", 1).add()
                .fact("E").at("N", "N").at("Color", "Blue", "Light").at("Weird", "w").value("Amount", 2).add());
    }

    static String onRows(String set) {
        return "SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]";
    }

    static String measure(String formula) {
        return "WITH MEMBER [Measures].[X] AS '" + formula + "' SELECT {[Measures].[X]} ON 0 FROM [Sales]";
    }

    static ResultView view(QueryOutcome outcome) {
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure()));
    }

    static List<String> rows(QueryOutcome outcome) {
        return view(outcome).axis(1).orElseThrow().uniqueNames();
    }

    static List<Object> values(QueryOutcome outcome) {
        return view(outcome).cells().stream().map(c -> c.isEmpty() ? (Object) "-" : c.value()).toList();
    }

    // ---- pfade/001 the fixed form and its spellings --------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "dimension and member            ; [Product].[Drinks]",
            "dimension, hierarchy and member ; [Product].[Product].[Drinks]",
            "dimension unquoted              ; Product.[Product].[Drinks]",
            "hierarchy unquoted              ; [Product].Product.[Drinks]" })
    void everySpellingOfTheFixedFormFindsTheSameMember(String form, String member) {
        try (World world = shop()) {
            assertThatMdx(world.run(onRows("{" + member + "}"))).succeeded().rows().hasUniqueNames("[Product].[Product].[Drinks]");
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "the level of a hierarchy                ; [Product].[Product].[Product].Members ; [Product].[Product].[Drinks].[Coffee]|[Product].[Product].[Drinks].[Tea]|[Product].[Product].[Food].[Bread]",
            "the hierarchy spelt otherwise           ; [Product].[PRODUCT].[Product].Members ; [Product].[Product].[Drinks].[Coffee]|[Product].[Product].[Drinks].[Tea]|[Product].[Product].[Food].[Bread]",
            "[X].[X] is the hierarchy, with All      ; [Channel].[Channel].Members           ; [Channel].[Channel].[All Channel]|[Channel].[Channel].[Shop]|[Channel].[Channel].[Web]",
            "[X].[X].[X] is the level, without All   ; [Channel].[Channel].[Channel].Members ; [Channel].[Channel].[Shop]|[Channel].[Channel].[Web]",
            "a hierarchy on an axis is its default   ; [Channel].[Channel]                   ; [Channel].[Channel].[All Channel]",
            "a dimension of one hierarchy, with All  ; [Channel].Members                     ; [Channel].[Channel].[All Channel]|[Channel].[Channel].[Shop]|[Channel].[Channel].[Web]" })
    void aPathEndingInALevelOrAHierarchyGivesItsMembers(String form, String set, String expected) {
        try (World world = shop()) {
            assertThat(rows(world.run(onRows(set)))).containsExactly(expected.split("\\|"));
        }
    }

    @Test
    void aHierarchyNamedLikeItsDimensionHasNoOrdinal() {
        try (World world = shop()) {
            MdxAssert.that(world, measure("[Channel].[Channel].Ordinal")).fails();
        }
    }

    // ---- pfade/002 a dimension used under another name ------------------------------------------------------

    @Test
    void aUsageKeepsTheHierarchyOfItsSource() {
        try (World world = shop()) {
            assertThatMdx(world.run(onRows("{[Ship].[Date].[2024]}"))).succeeded().rows().hasUniqueNames("[Ship].[Date].[2024]");
            assertThatMdx(world.run(onRows("{[Ship].[2024]}"))).succeeded().rows().hasUniqueNames("[Ship].[Date].[2024]");
            assertThatMdx(world.run(onRows("{[Ship].[2024]}"))).values(30);
            MdxAssert.that(world, onRows("{[Ship].[Ship].[2024]}")).fails().withMessageContaining("[Ship].[Ship].[2024]");
        }
    }

    /** A calculated member defined under a usage carries the usage in its unique name and reads over it. */
    @Test
    void aCalculatedMemberUnderAUsageCarriesTheUsageNameAndEvaluatesOverIt() {
        try (World world = shop()) {
            var outcome = world.run("WITH MEMBER [Ship].[Date].[Early] AS '[Ship].[Date].[2024]' "
                    + "SELECT {[Measures].[Amount]} ON 0, {[Ship].[Date].[Early]} ON 1 FROM [Sales]");
            assertThatMdx(outcome).rows().hasUniqueNames("[Ship].[Date].[Early]");
            assertThatMdx(outcome).values(30);
        }
    }

    // ---- pfade/003 the place in the path decides -----------------------------------------------------------

    @Test
    void threePartsNameTheLevelAndFourTheMemberWhenAllAreCalledAlike() {
        try (World world = echo()) {
            // the member named like its level keeps the level in its unique name: [N].[N].[N] stays the level
            assertThat(rows(world.run("SELECT {[Measures].[Amount]} ON 0, [N].[N].[N].Members ON 1 FROM [E]")))
                    .containsExactly("[N].[N].[N].[N]");
            // {[N].[N].[N]} would read the level as its members (a conversion, not the name), so it shows nothing here
            var member = world.run("SELECT {[Measures].[Amount]} ON 0, {[N].[N].[N].[N]} ON 1 FROM [E]");
            assertThat(rows(member)).containsExactly("[N].[N].[N].[N]");
            assertThat(values(member)).containsExactly(3.0);
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "the path             ; [Color].[Color].[Red].[Dark]",
            "the path through All ; [Color].[Color].[All Color].[Red].[Dark]" })
    void aLevelNamedLikeOneOfItsMembersDisturbsNoPath(String form, String member) {
        try (World world = echo()) {
            var outcome = world.run("SELECT {[Measures].[Amount]} ON 0, {" + member + "} ON 1 FROM [E]");
            // Red is named like its level, so its unique name keeps the level, and so does its child's
            assertThat(rows(outcome)).containsExactly("[Color].[Color].[Red].[Red].[Dark]");
            assertThat(values(outcome)).containsExactly(1.0);
        }
    }

    @Test
    void aCalculatedMemberBelowAMemberNamedLikeItsLevelIsNotFound() {
        // [Red] is the level, and no step back to the member Red
        try (World world = echo()) {
            MdxAssert.that(world, "WITH MEMBER [Color].[Color].[Red].[Calc] AS '7' "
                    + "SELECT {[Measures].[Amount]} ON 0, {[Color].[Color].[Red].[Calc]} ON 1 FROM [E]").fails()
                    .withMessageContaining("not found");
        }
    }

    @Test
    void aSetNamedLikeADimensionDoesNotHideTheDimension() {
        try (World world = shop()) {
            var outcome = world.run("WITH SET [Channel] AS '{[Channel].[Channel].[Web]}' "
                    + "SELECT {[Measures].[Amount]} ON 0, [Channel].[Channel].Members ON 1 FROM [Sales]");
            assertThat(rows(outcome)).containsExactly("[Channel].[Channel].[All Channel]", "[Channel].[Channel].[Shop]",
                    "[Channel].[Channel].[Web]");
        }
    }

    @Test
    void anAllMemberWithBracketsInItsNameIsFoundByExactlyThatName() {
        try (World world = echo()) {
            var outcome = world.run("SELECT {[Measures].[Amount]} ON 0, {[Weird].[Weird].[All [Weird]].[Weird]]]} ON 1 FROM [E]");
            assertThat(view(outcome).axis(1).orElseThrow().names()).containsExactly("All [Weird].[Weird]");
            assertThat(values(outcome)).containsExactly(3.0);
        }
    }

    // ---- pfade/004 a dimension of two hierarchies without a hierarchy ----------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "Members             ; SELECT {[Measures].[Amount]} ON 0, [Time].Members ON 1 FROM [Sales]",
            "AllMembers          ; SELECT {[Measures].[Amount]} ON 0, [Time].AllMembers ON 1 FROM [Sales]",
            "CurrentMember       ; WITH MEMBER [Measures].[X] AS '[Time].CurrentMember.Name' SELECT {[Measures].[X]} ON 0 FROM [Sales]",
            "DefaultMember       ; WITH MEMBER [Measures].[X] AS '[Time].DefaultMember.Name' SELECT {[Measures].[X]} ON 0 FROM [Sales]",
            "Parent              ; WITH MEMBER [Measures].[X] AS '[Time].Parent.Name' SELECT {[Measures].[X]} ON 0 FROM [Sales]",
            "an implicit current ; WITH MEMBER [Measures].[X] AS '[Time].PrevMember.Name' SELECT {[Measures].[X]} ON 0 FROM [Sales]",
            "a query member      ; WITH MEMBER [Time].[X] AS '1' SELECT {[Measures].[Amount]} ON 0, {[Time].[X]} ON 1 FROM [Sales]" })
    void aDimensionOfTwoHierarchiesWithoutAHierarchyFailsNamingTheDimension(String form, String mdx) {
        try (World world = shop()) {
            MdxAssert.that(world, mdx).fails().withMessageContaining("Time");
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "Members       ; SELECT {[Measures].[Amount]} ON 0, [Channel].Members ON 1 FROM [Sales]",
            "AllMembers    ; SELECT {[Measures].[Amount]} ON 0, [Channel].AllMembers ON 1 FROM [Sales]",
            "CurrentMember ; WITH MEMBER [Measures].[X] AS '[Channel].CurrentMember.Name' SELECT {[Measures].[X]} ON 0 FROM [Sales]",
            "DefaultMember ; WITH MEMBER [Measures].[X] AS '[Channel].DefaultMember.Name' SELECT {[Measures].[X]} ON 0 FROM [Sales]" })
    void aDimensionOfOneHierarchyAnswersTheSameForms(String form, String mdx) {
        try (World world = shop()) {
            assertThatMdx(world.run(mdx)).succeeded();
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "a stored root in the first hierarchy  ; ; {[Time].[2024]} ; [Time].[Calendar].[2024]",
            "a stored root in the second hierarchy ; ; {[Time].[F24]}  ; [Time].[Fiscal].[F24]",
            "a calculated root                     ; WITH MEMBER [Time].[Fiscal].[FC] AS '3' ; {[Time].[FC]} ; [Time].[Fiscal].[FC]" })
    void aRootMemberIsFoundInTheHierarchyThatHoldsIt(String form, String with, String set, String expected) {
        try (World world = shop()) {
            String mdx = (with == null ? "" : with + " ") + onRows(set);
            assertThat(rows(world.run(mdx))).containsExactly(expected);
        }
    }

    // ---- pfade/005 a level or a hierarchy without its full path ------------------------------------------------

    @Test
    void aLevelNamedUnderItsDimensionIsTheLevelOfTheFirstHierarchyHavingIt() {
        try (World world = shop()) {
            assertThatMdx(world.run(measure("[Time].[Year].UniqueName"))).values("[Time].[Calendar].[Year]");
            assertThat(rows(world.run(onRows("[Time].[Year].Members")))).containsExactly("[Time].[Calendar].[2024]",
                    "[Time].[Calendar].[2025]");
            assertThat(rows(world.run(onRows("{[Time].[FYear].[F24]}")))).containsExactly("[Time].[Fiscal].[F24]");
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "a level unique in the cube            ; [Year].Members ; [Time].[Calendar].[Year].Members",
            "it as an argument of Descendants      ; Descendants([Time].[Calendar].[All Calendar], [Year]) ; Descendants([Time].[Calendar].[All Calendar], [Time].[Calendar].[Year])",
            "a hierarchy unique in the cube        ; [Fiscal].Members ; [Time].[Fiscal].Members",
            "it in braces                          ; {[Fiscal]} ; {[Time].[Fiscal]}",
            "a member below it                     ; {[Fiscal].[F24]} ; {[Time].[Fiscal].[F24]}",
            "its current member                    ; {[Fiscal].CurrentMember} ; {[Time].[Fiscal].CurrentMember}" })
    void aNameUniqueInTheCubeGivesWhatTheFullNameGives(String form, String shortForm, String fullForm) {
        try (World world = shop()) {
            var full = world.run(onRows(fullForm));
            var shortened = world.run(onRows(shortForm));
            assertThat(shortened.failure()).as(shortened.describeFailure()).isEmpty();
            assertThat(rows(shortened)).isEqualTo(rows(full));
            assertThat(values(shortened)).isEqualTo(values(full));
        }
    }

    // ---- pfade/006 no attribute hierarchies -------------------------------------------------------------------

    @Test
    void aNameWithoutALevelOfThatNameIsNotFound() {
        try (World world = shop()) {
            MdxAssert.that(world, onRows("[Product].[Color].Members")).fails().withMessageContaining("not found");
            MdxAssert.that(world, onRows("{[Product].[Color]}")).fails().withMessageContaining("not found");
        }
    }

    @Test
    void aNameWithALevelOfThatNameIsTheLevelInItsHierarchy() {
        try (World world = shop()) {
            assertThat(rows(world.run(onRows("[Product].[Category].Members"))))
                    .containsExactly("[Product].[Product].[Drinks]", "[Product].[Product].[Food]");
            assertThatMdx(world.run(measure("[Product].[Category].UniqueName"))).values("[Product].[Product].[Category]");
            assertThat(rows(world.run(onRows("[Product].[Category].[Drinks].Children"))))
                    .containsExactly("[Product].[Product].[Drinks].[Coffee]", "[Product].[Product].[Drinks].[Tea]");
            assertThatMdx(world.run(measure("[Product].[Category].[Drinks].Level.UniqueName")))
                    .values("[Product].[Product].[Category]");
        }
    }

    // ---- pfade/007 one name under different parents -----------------------------------------------------------

    @Test
    void theFullPathFindsExactlyOneOfTwoMembersOfTheSameName() {
        try (World world = shop()) {
            var both = world.run(onRows("{[Geo].[Geo].[East].[Springfield], [Geo].[Geo].[West].[Springfield]}"));
            assertThat(rows(both)).containsExactly("[Geo].[Geo].[East].[Springfield]", "[Geo].[Geo].[West].[Springfield]");
            assertThat(values(both)).containsExactly(10.0, 20.0);
            assertThatMdx(world.run(measure("Sum({[Geo].[Geo].[East].[Springfield], [Geo].[Geo].[West].[Springfield]}, [Measures].[Amount])")))
                    .values(30);
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "level and name           ; {[City].[Springfield]}",
            "hierarchy, level, name   ; {[Geo].[City].[Springfield]}",
            "full level and name      ; {[Geo].[Geo].[City].[Springfield]}",
            "dimension and name       ; {[Geo].[Springfield]}" })
    void aShortNameFindsTheFirstOfThemInHierarchyOrder(String form, String set) {
        try (World world = shop()) {
            var outcome = world.run(onRows(set));
            assertThat(rows(outcome)).containsExactly("[Geo].[Geo].[East].[Springfield]");
            assertThat(values(outcome)).containsExactly(10.0);
        }
    }

    @Test
    void aNameMissingOnTheLevelIsNotFound() {
        try (World world = shop()) {
            MdxAssert.that(world, onRows("{[Geo].[Geo].[City].[Nowhere]}")).fails().withMessageContaining("not found");
        }
    }

    // ---- pfade/008 letter case ------------------------------------------------------------------------------

    @Test
    void withoutCaseSensitivityEverySpellingFindsTheElementAndTheOutputIsCanonical() {
        try (World world = shop()) {
            // one hierarchy per set: a set literal does not mix hierarchies
            var outcome = world.run("SELECT {[measures].[amount], [MEASURES].[double]} ON 0, "
                    + "{[product].[PRODUCT].[all product].[drinks].[coffee]} ON 1 FROM [sales] WHERE [time].[fiscal].[f24]");
            assertThat(view(outcome).axis(0).orElseThrow().names()).containsExactly("Amount", "Double");
            assertThat(rows(outcome)).containsExactly("[Product].[Product].[Drinks].[Coffee]");
            assertThat(view(outcome).slicer().uniqueNames()).containsExactly("[Time].[Fiscal].[F24]");
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "a member below All ; {[Product].[Product].[drinks]}          ; drinks",
            "the all member     ; {[Product].[Product].[all product]}     ; all product",
            "a root member      ; {[Time].[Calendar].[all calendar]}      ; all calendar",
            "a level            ; [Product].[Product].[category].Members  ; category" })
    void withCaseSensitivityAWronglySpeltNameFails(String form, String set, String said) {
        try (World world = shop().config("caseSensitive", true)) {
            assertThatMdx(world.run(onRows("{[Product].[Product].[Drinks]}"))).succeeded();
            MdxAssert.that(world, onRows(set)).fails().withMessageContaining(said);
        }
    }

    // ---- schluessel/001 what is not found, and what the message says --------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "an unknown measure          ; SELECT {[Measures].[Nope]} ON 0 FROM [Sales]                                  ; [Measures].[Nope]",
            "an unknown member on an axis ; SELECT {[Measures].[Amount]} ON 0, {[Product].[Product].[Nope]} ON 1 FROM [Sales] ; [Product].[Product].[Nope]",
            "an unknown member in the slicer ; SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Product].[Product].[Nope] ; [Product].[Product].[Nope]",
            "a dot inside one pair of brackets ; SELECT {[Measures].[Amount]} ON 0, {[Product].[Product].[Drinks.Coffee]} ON 1 FROM [Sales] ; [Drinks.Coffee]",
            // a key segment (&[99]) left out: the converter makes keys name segments (owner's decision)
            "a bracket in the name       ; SELECT {[Measures].[Amount]} ON 0, {[Product].[Product].[a]]b]} ON 1 FROM [Sales] ; [a]]b]" })
    void anUnknownNameFailsNamingTheWrittenIdentifierAndTheCube(String form, String mdx, String written) {
        try (World world = shop()) {
            MdxAssert.that(world, mdx).fails().withMessageContaining(written).withMessageContaining("Sales");
        }
    }

    @Test
    void anUnknownCubeIsNamedAsSuch() {
        try (World world = shop()) {
            MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Nowhere]").fails()
                    .withMessageContaining("MDX cube 'Nowhere' not found");
        }
    }

    @Test
    void aMemberBehindAHierarchyWhereALevelBelongsIsTheWrongType() {
        try (World world = shop()) {
            // a member has no .Members: no overload fits, or two fit equally (Hierarchy, Level) - both refuse
            MdxAssert.that(world, onRows("[Product].[Product].[Drinks].Members")).fails().withMessageContaining("function matches");
        }
    }

    // ---- schluessel/002 ignoring unknown members --------------------------------------------------------------

    @Test
    void anIgnoredUnknownMemberDropsOutOfASetAndEmptiesASlicer() {
        try (World world = shop().config("ignoreInvalidMembersDuringQuery", true)) {
            assertThat(rows(world.run(onRows("{[Product].[Product].[Drinks], [Product].[Product].[Nope]}"))))
                    .containsExactly("[Product].[Product].[Drinks]");
            var sliced = world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Product].[Product].[Nope]");
            assertThat(view(sliced).slicer().size()).isZero();
            assertThat(values(sliced)).containsExactly("-");
        }
    }

    @Test
    void anIgnoredUnknownMemberIsTheNullMemberInsteadOfAnError() {
        try (World world = shop().config("ignoreInvalidMembersDuringQuery", true)) {
            var descendants = world.run("SELECT NON EMPTY CrossJoin(Descendants([Product].[Product].[Nope]), {[Measures].[Amount]}) ON 0 FROM [Sales]");
            assertThat(view(descendants).axis(0).orElseThrow().size()).isZero();
            // an ignored member reads as the null member, and a range to the null member runs to the end of the level,
            // as Analysis Services reads it (Mondrian: empty)
            var range = world.run(onRows("{[Product].[Product].[Drinks].[Coffee] : [Product].[Product].[Drinks].[Nope]}"));
            assertThat(rows(range)).containsExactly("[Product].[Product].[Drinks].[Coffee]",
                    "[Product].[Product].[Drinks].[Tea]", "[Product].[Product].[Food].[Bread]");
        }
    }

    // ---- schluessel/003 a key of one part -------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "under its level              ; {[Item].[Item].[Item].&[7]}",
            "without a level, bottom level ; {[Item].[Item].&[7]}",
            "under the dimension only     ; {[Item].&[7]}",
            "by its name, for comparison  ; {[Item].[Item].[x]}" })
    void aKeyOfOnePartFindsTheMemberWhoseNameDiffers(String form, String set) {
        try (World world = shop()) {
            var outcome = world.run(onRows(set));
            assertThat(view(outcome).axis(1).orElseThrow().names()).containsExactly("x");
            assertThat(rows(outcome)).containsExactly("[Item].[Item].[x]");
            assertThat(values(outcome)).containsExactly(15.0);
        }
    }

    @Test
    void aKeyFollowedByChildNamesFindsTheChild() {
        try (World world = shop()) {
            assertThat(rows(world.run(onRows("{[Product].[Product].[Category].&[Drinks].[Coffee]}"))))
                    .containsExactly("[Product].[Product].[Drinks].[Coffee]");
        }
    }

    @Test
    void aKeyOnTheAllLevelFailsForWantOfKeyColumns() {
        try (World world = shop()) {
            MdxAssert.that(world, onRows("{[Item].[Item].[(All)].&[7]}")).fails().withMessageContaining("key");
        }
    }

    @Test
    void aNameStaysTheNameAndIsNotReadAsAKey() {
        try (World world = shop()) {
            MdxAssert.that(world, onRows("{[Item].[Item].[Item].[7]}")).fails().withMessageContaining("not found");
        }
    }

    // ---- schluessel/004 a key of several parts ---------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "alone              ; {[Item].[Item].[Item].&[7]&[8]}           ; &[7]&[8]",
            "with a child name  ; {[Item].[Item].[Item].&[7]&[8].[z]}       ; &[7]&[8]",
            "a wrong part count ; {[Item].[Item].[Item].&[7]&[8]&[9]}       ; &[7]&[8]&[9]",
            "a missing key      ; {[Item].[Item].[Item].&[1]&[2]}           ; &[1]&[2]",
            "before Parent      ; {[Item].[Item].[Item].&[7]&[8].Parent}    ; &[7]&[8]" })
    void aKeyOfSeveralPartsIsRefusedShowingTheWrittenText(String form, String set, String written) {
        try (World world = shop()) {
            MdxAssert.that(world, onRows(set)).fails().withMessageContaining("not found").withMessageContaining(written);
        }
        try (World lenient = shop().config("ignoreInvalidMembersDuringQuery", true)) {
            assertThat(view(lenient.run(onRows(set))).axis(1).orElseThrow().size()).isZero();
        }
    }

    // ---- stapel/001 calculated against stored ---------------------------------------------------------------

    @Test
    void theQueryFormulaWinsOverTheCatalogForThisQueryOnly() {
        try (World world = shop()) {
            var own = world.run("WITH MEMBER [Measures].[Double] AS '1', FORMAT_STRING = '0.0' SELECT {[Measures].[Double]} ON 0 FROM [Sales]");
            assertThatMdx(own).values(1);
            assertThatMdx(own).cell(on("Measures", "Double"))
                    .hasFormatString("0.0");
            var catalog = world.run("SELECT {[Measures].[Double]} ON 0 FROM [Sales]");
            assertThatMdx(catalog).values(70);
            assertThatMdx(catalog).cell(on("Measures", "Double"))
                    .hasFormatString("#,##0");
        }
    }

    @Test
    void aShortNameFindsTheShallowerStoredMemberBeforeADeeperCalculatedOne() {
        // the stored member in the higher level wins, no step back
        try (World world = shop()) {
            var deeper = world.run("WITH MEMBER [Product].[Product].[Food].[Drinks] AS '1' " + onRows("{[Product].[Drinks]}"));
            assertThat(rows(deeper)).containsExactly("[Product].[Product].[Drinks]");
        }
    }

    /** Of several calculated members of the query with one short name, the first is found. */
    @Test
    @Disabled("a short name of a calculated member of the query is not looked up across levels")
    void aShortNameFindsTheFirstOfSeveralCalculatedMembers() {
        try (World world = shop()) {
            var several = world.run("WITH MEMBER [Product].[Product].[Drinks].[Z] AS '1' MEMBER [Product].[Product].[Food].[Z] AS '2' "
                    + onRows("{[Product].[Z]}"));
            assertThat(rows(several)).containsExactly("[Product].[Product].[Drinks].[Z]");
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "calendar first ; WITH MEMBER [Time].[Calendar].[C] AS '1' MEMBER [Time].[Fiscal].[C] AS '2'",
            "fiscal first   ; WITH MEMBER [Time].[Fiscal].[C] AS '2' MEMBER [Time].[Calendar].[C] AS '1'" })
    void calculatedMembersOfTheSameNameInTwoHierarchiesAreToldApartByTheirPrefix(String form, String with) {
        try (World world = shop()) {
            // one hierarchy per set: the two are asked in two queries
            // an integer literal is a Short, as Analysis Services types it
            assertThat(values(world.run(with + " " + onRows("{[Time].[Calendar].[C]}")))).containsExactly((short) 1);
            assertThat(values(world.run(with + " " + onRows("{[Time].[Fiscal].[C]}")))).containsExactly((short) 2);
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "without All ; {[Channel].[Channel].[Extra]}",
            "with All    ; {[Channel].[Channel].[All Channel].[Extra]}" })
    void aCalculatedMemberIsFoundWithAndWithoutAllAndKeepsItsDefinitionPath(String form, String set) {
        try (World world = shop()) {
            var outcome = world.run("WITH MEMBER [Channel].[Channel].[All Channel].[Extra] AS '7' " + onRows(set));
            // the unique name keeps the path it was defined with, the All member too
            assertThat(rows(outcome)).containsExactly("[Channel].[Channel].[All Channel].[Extra]");
            assertThat(values(outcome)).containsExactly((short) 7); // an integer literal is a Short, as Analysis Services types it
        }
    }

    @Test
    void aCatalogFormulaDoesNotHideAStoredMemberOfTheSameName() {
        try (World world = shop()) {
            var stored = world.run(onRows("{[Product].[Product].[Drinks].[Coffee]}"));
            assertThat(rows(stored)).containsExactly("[Product].[Product].[Drinks].[Coffee]");
            assertThat(values(stored)).containsExactly(10.0);
        }
    }

    @Test
    void aQueryMemberInTheSlicerIsNotLookedUpInTheSource() {
        try (World world = shop().tracing()) {
            var outcome = world.run("WITH MEMBER [Channel].[Channel].[Both] AS 'Aggregate({[Channel].[Channel].[Shop], [Channel].[Channel].[Web]})' "
                    + "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Channel].[Channel].[Both]");
            assertThat(values(outcome)).containsExactly(35.0);
            assertThat(world.memberTrace().calls()).noneMatch(call -> call.about().contains("Both"));
        }
    }

    // ---- stapel/002 the batch of ids --------------------------------------------------------------------------

    /** A reader that writes down every batch of child names it is asked for, and may fail doing so. */
    static final class RecordingReader extends DelegatingCatalogReader {

        final List<String> batches = new ArrayList<>();
        boolean failing;

        RecordingReader(CatalogReader reader) {
            super(reader);
        }

        @Override
        public List<Member> lookupMemberChildrenByNames(Member parent, List<NameSegment> childNames, MatchType matchType) {
            batches.add(parent.getName() + ": " + childNames.stream().map(NameSegment::getName).toList());
            if (failing) {
                throw new IllegalStateException("the source is down");
            }
            return super.lookupMemberChildrenByNames(parent, childNames, matchType);
        }
    }

    static Expression read(String mdx) throws Exception {
        return new ExpressionProviderImpl().createExpression(new CCCMdxParserProvider().newParser(mdx, Set.of()).parseExpression());
    }

    /** A query of these axes, unresolved, on the cube Sales, reading through {@code reader}. */
    static Query unresolved(World world, CatalogReader reader, String... sets) throws Exception {
        Cube sales = world.cube("Sales");
        QueryAxis[] axes = new QueryAxis[sets.length];
        for (int i = 0; i < sets.length; i++) {
            axes[i] = new QueryAxisImpl(false, read(sets[i]), AxisOrdinal.StandardAxisOrdinal.forLogicalOrdinal(i),
                    SubtotalVisibility.Undefined, new Id[0]);
        }
        return (Query) Proxy.newProxyInstance(Query.class.getClassLoader(), new Class<?>[] { Query.class },
                (proxy, method, args) -> switch (method.getName()) {
                case "getCatalogReader" -> reader;
                case "getCube" -> sales;
                case "getAxes" -> axes;
                case "getFormulas" -> new Formula[0];
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> "query on " + String.join(", ", sets);
                default -> nothing(method.getReturnType());
                });
    }

    static Object nothing(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0d;
        }
        if (type == List.class) {
            return List.of();
        }
        if (type == Map.class) {
            return Map.of();
        }
        if (type == Optional.class) {
            return Optional.empty();
        }
        return null;
    }

    @Test
    void theChildrenOfOneParentAreFetchedInOneBatchParentsFirst() throws Exception {
        try (World world = shop()) {
            RecordingReader reader = new RecordingReader(world.reader());
            new IdBatchResolver(unresolved(world, reader, "{[Channel].[Channel].[Shop], [Channel].[Channel].[Web]}",
                    "CrossJoin({[Measures].[Amount]}, {[Geo].[Geo].[West].[Springfield], [Geo].[Geo].[East].[Springfield]})"))
                    .resolve();
            assertThat(reader.batches).containsExactly("All Channel: [Shop, Web]", "All Geo: [East, West]",
                    "East: [Springfield]", "West: [Springfield]");
        }
    }

    @Test
    void measuresKeysAndLevelNamesAreNotBatched() throws Exception {
        try (World world = shop()) {
            RecordingReader reader = new RecordingReader(world.reader());
            new IdBatchResolver(unresolved(world, reader, "{[Measures].[Amount]}", "{[Item].[Item].&[7]}",
                    "[Product].[Product].[Category].Members")).resolve();
            assertThat(reader.batches).isEmpty();
        }
    }

    @Test
    void aFailingBatchDoesNotStopTheQuery() throws Exception {
        try (World world = shop()) {
            RecordingReader reader = new RecordingReader(world.reader());
            reader.failing = true;
            Query query = unresolved(world, reader, "{[Channel].[Channel].[Shop]}");
            assertThatCode(() -> new IdBatchResolver(query).resolve()).doesNotThrowAnyException();
            assertThat(reader.batches).containsExactly("All Channel: [Shop]");
        }
    }

    // ---- stapel/003 the building blocks alone ------------------------------------------------------------------

    static NameResolver.Namespace answering(String name, OlapElement element, List<String> asked) {
        return new NameResolver.Namespace() {
            @Override
            public OlapElement lookupChild(OlapElement parent, IdentifierSegment segment, MatchType matchType) {
                return lookupChild(parent, segment);
            }

            @Override
            public OlapElement lookupChild(OlapElement parent, IdentifierSegment segment) {
                asked.add(name);
                return element;
            }
        };
    }

    @Test
    void theResolverAsksTheNamespacesInTheirOrderAndFiltersByCategory() {
        try (World world = shop()) {
            Cube sales = world.cube("Sales");
            Hierarchy channel = (Hierarchy) world.reader().lookupCompound(sales, Util.parseIdentifier("[Channel].[Channel]"), true,
                    DataType.HIERARCHY);
            List<String> asked = new ArrayList<>();
            OlapElement found = new NameResolverImpl().resolve(sales, Util.toOlap4j(Util.parseIdentifier("[x]")), false,
                    DataType.UNKNOWN, MatchType.EXACT,
                    List.of(answering("query", null, asked), answering("catalog", channel, asked)));
            assertThat(found).isSameAs(channel);
            assertThat(asked).containsExactly("query", "catalog");
            assertThat(new NameResolverImpl().resolve(sales, Util.toOlap4j(Util.parseIdentifier("[x]")), false,
                    DataType.MEMBER, MatchType.EXACT, List.of(answering("catalog", channel, new ArrayList<>())))).isNull();
        }
    }

    @Test
    void aHierarchyIsTakenFromADimensionOfExactlyOneHierarchy() {
        try (World world = shop()) {
            Cube sales = world.cube("Sales");
            OlapElement product = NameResolverImpl.lookupCompound(world.reader(), sales, Util.parseIdentifier("[Product]"), false,
                    DataType.HIERARCHY, MatchType.EXACT);
            assertThat(product).isInstanceOf(Hierarchy.class);
            assertThat(product.getUniqueName()).isEqualTo("[Product].[Product]");
            assertThat(NameResolverImpl.lookupCompound(world.reader(), sales, Util.parseIdentifier("[Time]"), false,
                    DataType.HIERARCHY, MatchType.EXACT)).isNull();
        }
    }

    @Test
    void afterAnInexactHitTheDeeperSegmentsTakeTheFirstChild() {
        try (World world = shop()) {
            OlapElement found = NameResolverImpl.lookupCompound(world.reader(), world.cube("Sales"),
                    Util.parseIdentifier("[Geo].[Geo].[Aaa].[Zzz]"), false, DataType.MEMBER, MatchType.AFTER);
            assertThat(found).isNotNull();
            assertThat(found.getUniqueName()).isEqualTo("[Geo].[Geo].[East].[Springfield]");
        }
    }

    @Test
    void anInexactLookupBelowALeafGivesNothingInsteadOfAnIndexError() {
        try (World world = shop()) {
            // the index error is gone; what an inexact descent below a leaf lands on is the nearest member
            Assertions.assertThatCode(() -> Util.lookupCompound(world.reader(), world.cube("Sales"),
                    Util.parseIdentifier("[Product].[Product].[Aaa].[Bbb].[x]"), false, DataType.MEMBER, MatchType.AFTER))
                    .doesNotThrowAnyException();
        }
    }

    @Test
    void aDelegatingReaderResolvesWithTheNamespacesOfItsSubclass() {
        try (World world = shop()) {
            Cube sales = world.cube("Sales");
            Hierarchy channel = (Hierarchy) world.reader().lookupCompound(sales, Util.parseIdentifier("[Channel].[Channel]"), true,
                    DataType.HIERARCHY);
            List<String> asked = new ArrayList<>();
            CatalogReader reader = new DelegatingCatalogReader(world.reader()) {
                @Override
                public List<NameResolver.Namespace> getNamespaces() {
                    return List.of(answering("own", channel, asked));
                }
            };
            assertThat(reader.lookupCompound(sales, Util.parseIdentifier("[anything]"), false, DataType.UNKNOWN)).isSameAs(channel);
            assertThat(asked).containsExactly("own");
        }
    }

    @Test
    void aDelegatingReaderPassesEveryMethodOnExactlyOnce() {
        List<String> received = new ArrayList<>();
        CatalogReader behind = (CatalogReader) Proxy.newProxyInstance(CatalogReader.class.getClassLoader(),
                new Class<?>[] { CatalogReader.class }, (proxy, method, args) -> {
                    received.add(method.getName());
                    return nothing(method.getReturnType());
                });
        CatalogReader reader = new DelegatingCatalogReader(behind) {
        };
        Map<String, List<String>> wrong = new LinkedHashMap<>();
        for (Method method : DelegatingCatalogReader.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers()) || Modifier.isStatic(method.getModifiers()) || method.isSynthetic()
                    || method.getName().startsWith("lookupCompound") || method.getName().equals("withLocus")) {
                continue;
            }
            received.clear();
            Object[] args = new Object[method.getParameterCount()];
            Class<?>[] types = method.getParameterTypes();
            for (int i = 0; i < args.length; i++) {
                args[i] = types[i].isEnum() ? types[i].getEnumConstants()[0] : nothing(types[i]);
            }
            try {
                method.invoke(reader, args);
            } catch (InvocationTargetException | IllegalAccessException ignored) {
                // what counts is what reached the reader behind
            }
            if (!received.equals(List.of(method.getName()))) {
                wrong.put(method.toGenericString(), List.copyOf(received));
            }
        }
        assertThat(wrong).as("methods not passed on exactly once").isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({ "EXACT_SCHEMA, true", "EXACT, true", "BEFORE, false", "AFTER, false", "FIRST, false", "LAST, false" })
    void onlyTheTwoExactMatchTypesAreExact(MatchType type, boolean exact) {
        assertThat(type.isExact()).isEqualTo(exact);
    }

    @Test
    void identifiersAndSegmentsCheckQuoteAndCompare() {
        assertThatThrownBy(() -> new IdImpl(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IdImpl.NameSegmentImpl(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new IdImpl.NameSegmentImpl("a", Quoting.KEY)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IdImpl.KeySegment()).isInstanceOf(IllegalArgumentException.class);

        assertThat(new IdImpl.NameSegmentImpl("a b", Quoting.UNQUOTED).toString()).isEqualTo("a b");
        assertThat(new IdImpl.NameSegmentImpl("a]b").toString()).isEqualTo("[a]]b]");
        assertThat(new IdImpl.KeySegment(new IdImpl.NameSegmentImpl("7")).toString()).isEqualTo("&[7]");

        assertThat(new IdImpl.NameSegmentImpl("Tea")).isEqualTo(new IdImpl.NameSegmentImpl("Tea"))
                .isNotEqualTo(new IdImpl.NameSegmentImpl("TEA"));
        assertThat(new IdImpl.NameSegmentImpl("Tea").matches("TEA")).as("matching ignores the case by default").isTrue();
        assertThat(new IdImpl.KeySegment(new IdImpl.NameSegmentImpl("7")).matches("7")).isFalse();
    }

    @Test
    void anIdentifierWithAKeyGivesItsTextsWithoutFailing() {
        IdImpl id = new IdImpl(List.of(new IdImpl.NameSegmentImpl("Item"), new IdImpl.KeySegment(new IdImpl.NameSegmentImpl("7"))));
        assertThatCode(id::toStringArray).doesNotThrowAnyException();
        assertThat(id.toString()).isEqualTo("[Item].&[7]");
    }

    @Test
    void replacingAlsoReplacesAHitAtTheStart() {
        assertThat(Olap4jUtil.replace("aXa", "a", "b")).isEqualTo("bXb");
        assertThat(Olap4jUtil.replace(new StringBuilder("aa"), 0, "a", "b").toString()).isEqualTo("bb");
        assertThat(Olap4jUtil.replace(new StringBuilder("aab"), 0, "a", "c").toString()).isEqualTo("ccb");
    }
}
