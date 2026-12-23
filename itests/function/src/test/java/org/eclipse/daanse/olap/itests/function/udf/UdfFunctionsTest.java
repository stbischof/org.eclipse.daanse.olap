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
package org.eclipse.daanse.olap.itests.function.udf;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.function.FunctionInterface;
import org.eclipse.daanse.olap.findings.FindingException;
import org.eclipse.daanse.olap.function.services.standard.StandardFunctions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.FunctionDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.runtime.LambdaFunctionDefinition;
import org.eclipse.daanse.olap.runtime.LayeredFunctionService;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The functions of the daanse.udf library (MATCHES, NullValue, Val, LastNonEmpty) and the functions a
 * catalog brings along in Java.
 *
 * <pre>
 * City: Berlin (10), Bern (20), Bonn (no fact), "Sankt Pölten" (5), "Quote \"Q\"" (1)
 * Y: 2022 (3), 2023 (4), 2024 (no fact)              clock 2024-03-15
 * catalog functions: Twice(x), Sum2(a, b), Shout(s), Year2(d), Sum ( = the built-in's name)
 * </pre>
 */
class UdfFunctionsTest {

    static final LocalDateTime NOW = LocalDateTime.of(2024, 3, 15, 12, 0);

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .function("Twice", x -> x * 2)
            .function("Sum2", (a, b) -> a + b)
            .function("Shout", ValueKind.STRING, List.of(ValueKind.STRING), a -> a[0] == null ? null : a[0] + "!")
            .function("Boom", ValueKind.NUMERIC, List.of(ValueKind.NUMERIC), a -> { throw new IllegalStateException("the body says no"); })
            .function("Sum", ValueKind.NUMERIC, List.of(ValueKind.NUMERIC), a -> 1000.0)
            .function("Kinds", ValueKind.STRING, List.of(ValueKind.INTEGER, ValueKind.BOOLEAN, ValueKind.DATE),
                    a -> (a[0] == null ? "null" : a[0].getClass().getSimpleName()) + "/" + (a[1] == null ? "null" : a[1].getClass().getSimpleName()) + "/" + (a[2] == null ? "null" : a[2].getClass().getSimpleName()))
            .function("YearOf", ValueKind.STRING, List.of(ValueKind.TIMESTAMP), a -> a[0] == null ? null : "Y" + ((LocalDateTime) a[0]).getYear())
            .cube("Sales", c -> c
                    .dimension("City", d -> d.hierarchy(h -> h.allMember("All City").level("City")))
                    .dimension("Y", d -> d.hierarchy(h -> h.allMember("All Y").level("Y")))
                    .dimension("Place", d -> d.hierarchy(h -> h.allMember("All Place").level("Region").level("Town")))
                    .measure("X")
                    .calculatedMember("Nil", "NullValue()", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("InBerlin", "([Measures].[X], [City].[City].[Berlin])", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("FromFunction", "Twice([Measures].[X])", m -> m.hierarchy("[Measures]"))
                    .namedSet("Loud", "Filter([City].[City].[City].Members, [City].[City].CurrentMember.Name MATCHES \"B.*\")"))
            .build(), store -> {
                store.fact("Sales").at("City", "Berlin").at("Y", "2022").value("X", 10).add()
                        .fact("Sales").at("City", "Bern").at("Y", "2023").value("X", 20).add()
                        .fact("Sales").at("City", "Sankt Pölten").at("Y", "2022").value("X", 5).add()
                        .fact("Sales").at("City", "Quote \"Q\"").at("Y", "2023").value("X", 1).add();
                store.members("City").add("Bonn");
                store.members("Y").add("2024");
                // two regions in reverse key order, a town of the same name under each, captions of their own
                store.members("Place")
                        .addPath(MemberSpec.of("R1", "Rhein").orderKey(2), MemberSpec.of("N1", "Neustadt").caption("Neustadt am Rhein"))
                        .addPath(MemberSpec.of("R2", "Main").orderKey(1), MemberSpec.of("N2", "Neustadt").caption("Neustadt am Main"))
                        .addPath(MemberSpec.of("R2", "Main").orderKey(1), MemberSpec.of("A2", "Altstadt").caption("Altstadt am Main"));
            }).clock(Clock.fixed(NOW.atZone(ZoneId.of("Europe/Berlin")).toInstant(), ZoneId.of("Europe/Berlin"))));

    private static final String CITIES = "[City].[City].[City].Members";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    private static void value(World world, String formula, Object expected) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    private static void names(World world, String set, String... expected) {
        var result = world.run("SELECT {[Measures].[X]} ON 0, " + set + " ON 1 FROM [Sales]");
        if (expected.length == 0) {
            assertThatMdx(result).rows().isEmpty();
        } else {
            assertThatMdx(result).rows().hasNames(expected);
        }
    }

    // ---- 001 MATCHES ------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "B.*                 ; Berlin,Bern,Bonn",
            "Ber                 ; ''",
            ".*n                 ; Berlin,Bern,Sankt Pölten,Bonn",
            "(?i)berlin          ; Berlin",
            "berlin              ; ''",
            "Sankt P.lten        ; Sankt Pölten",
            "[BS].*              ; Berlin,Bern,Sankt Pölten,Bonn" })
    void matchesIsAWholeTextMatch(String pattern, String expected, World world) {
        String set = "Filter(" + CITIES + ", [City].[City].CurrentMember.Name MATCHES \"" + pattern + "\")";
        names(world, set, expected.isEmpty() ? new String[0] : expected.split(","));
    }

    /** Quoted special characters: a quotation mark (doubled in MDX), brackets and a semicolon in a \Q...\E block. */
    @Test
    void aQuotedPatternRunsWithoutError(World world) {
        names(world, "Filter(" + CITIES + ", [City].[City].CurrentMember.Name MATCHES \"\\QQuote \"\"Q\"\"\\E\")", "Quote \"Q\"");
        value(world, "\"a;b(c)\" MATCHES \"\\Qa;b(c)\\E\"", true);
    }

    @Test
    void notMatchesAndTheSumOverNothing(World world) {
        names(world, "Filter(" + CITIES + ", NOT [City].[City].CurrentMember.Name MATCHES \"B.*\")", "Sankt Pölten", "Quote \"Q\"");
        value(world, "\"abc\" MATCHES \"a.c\"", true);
        value(world, "\"abc\" MATCHES \"b\"", false);
        value(world, "\"a;b(c)\" MATCHES \"\\Qa;b(c)\\E\"", true);
        value(world, "Sum(Filter(" + CITIES + ", [City].[City].CurrentMember.Name MATCHES \"Z.*\"), [Measures].[X])", null);
        assertThatMdx(world.run(asked("Sum(Filter(" + CITIES + ", [City].[City].CurrentMember.Name MATCHES \"Z.*\"), [Measures].[X])"))).cell(on("Measures", "Asked")).isEmpty();
        names(world, "[Loud]", "Berlin", "Bern", "Bonn");
    }

    // ---- 002 MATCHES on .Caption and .Name, same names under different parents, parents' order --------------

    @Test
    void captionAndNameAreDifferentTextsAndTheParentsOrderHolds(World world) {
        String towns = "[Place].[Place].[Town].Members";
        var byCaption = world.run("SELECT {[Measures].[X]} ON 0, Filter(" + towns + ", [Place].[Place].CurrentMember.Caption MATCHES \"Neustadt am .*\") ON 1 FROM [Sales]");
        assertThatMdx(byCaption).rows().hasSize(2);
        assertThatMdx(byCaption).rows().hasUniqueNames("[Place].[Place].[Rhein].[Neustadt]", "[Place].[Place].[Main].[Neustadt]");
        var byName = world.run("SELECT {[Measures].[X]} ON 0, Filter(" + towns + ", [Place].[Place].CurrentMember.Name MATCHES \"Neustadt\") ON 1 FROM [Sales]");
        assertThatMdx(byName).rows().hasUniqueNames("[Place].[Place].[Rhein].[Neustadt]", "[Place].[Place].[Main].[Neustadt]");
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter(" + towns + ", [Place].[Place].CurrentMember.Caption MATCHES \"Neustadt\") ON 1 FROM [Sales]")).rows().isEmpty();
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter(" + towns + ", [Place].[Place].CurrentMember.Name MATCHES \"Altstadt\") ON 1 FROM [Sales]")).rows().position(0).member("Place").hasCaption("Altstadt am Main");
    }

    /**
     * The children follow the order key of their parents (Main before Rhein), not the declaration, on levels that
     * are ordered by their keys; MATCHES on the name finds the town of the same name under both, in that order.
     */
    @Test
    void theChildrenFollowTheOrderKeyOfTheirParents() {
        try (World ordered = World.of(Olap.catalog("Ordered")
                .cube("Sales", c -> c.dimension("Place", d -> d.hierarchy(h -> h.allMember("All Place")
                        .level("Region", l -> l.ordered()).level("Town", l -> l.ordered()))).measure("X"))
                .build(), store -> store.members("Place")
                        .addPath(MemberSpec.of("R1", "Rhein").orderKey(2), MemberSpec.of("N1", "Neustadt"))
                        .addPath(MemberSpec.of("R2", "Main").orderKey(1), MemberSpec.of("N2", "Neustadt"))
                        .addPath(MemberSpec.of("R2", "Main").orderKey(1), MemberSpec.of("A2", "Altstadt")))) {
            names(ordered, "[Place].[Place].[Region].Members", "Main", "Rhein");
            // the towns carry no key of their own: under each region they keep the order of the source
            names(ordered, "[Place].[Place].[Town].Members", "Neustadt", "Altstadt", "Neustadt");
            assertThatMdx(ordered.run("SELECT {[Measures].[X]} ON 0, Filter([Place].[Place].[Town].Members, "
                    + "[Place].[Place].CurrentMember.Name MATCHES \"Neustadt\") ON 1 FROM [Sales]")).rows()
                    .hasUniqueNames("[Place].[Place].[Main].[Neustadt]", "[Place].[Place].[Rhein].[Neustadt]");
        }
    }

    // ---- 003 MATCHES as an operator: signature, NULL, bad pattern -----------------------------------------

    @Test
    void matchesIsAnInfixOperatorOfTheUdfLibrary(World world) {
        var registry = StandardFunctions.standard();
        var resolvers = registry.getResolvers(new InfixOperationAtom("MATCHES"));
        Assertions.assertEquals(1, resolvers.size());
        var metaData = resolvers.get(0).getRepresentativeFunctionMetaDatas().get(0);
        Assertions.assertEquals(DataType.LOGICAL, metaData.returnCategory());
        Assertions.assertArrayEquals(new DataType[] { DataType.STRING, DataType.STRING }, metaData.parameterDataTypes());
        Assertions.assertEquals(Optional.of("daanse.udf"), metaData.libraryName());
        // a member operand reaches MATCHES through its cell value (MEMBER to STRING is a conversion); a set does not
        MdxAssert.that(world, asked("{[City].[City].[Berlin]} MATCHES \"B.*\"")).fails().withMessageContaining("MATCHES");
        MdxAssert.that(world, asked("1 MATCHES \"B.*\"")).fails().withMessageContaining("MATCHES");
    }

    @Test
    void anEmptyOperandIsEmptyAndABadPatternIsAnErrorCell(World world) {
        assertThatMdx(world.run(asked("NULL MATCHES \"a\""))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("\"a\" MATCHES NULL"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("[Measures].[Nil] MATCHES \"a\""))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("\"a\" MATCHES \"(\""))).cell(on("Measures", "Asked")).hasErrorContaining("MATCHES");
        assertThatMdx(world.run(asked("\"a\" MATCHES \"[\""))).cell(on("Measures", "Asked")).hasErrorContaining("[");
    }

    // ---- 004 NullValue ---------------------------------------------------------------------------------------

    @Test
    void nullValueIsAnEmptyCell(World world) {
        assertThatMdx(world.run(asked("NullValue()"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("NullValue()"))).cell(on("Measures", "Asked")).isFormattedAs("");
        value(world, "IsEmpty(NullValue())", true);
        value(world, "NullValue() = NullValue()", true);
        value(world, "NullValue() = 0", true);
        value(world, "NullValue() + 1", 1);
        value(world, "NullValue() * 5", null);
        assertThatMdx(world.run(asked("NullValue() * 5"))).cell(on("Measures", "Asked")).isEmpty();
        value(world, "IsEmpty([Measures].[Nil])", true);
        MdxAssert.that(world, asked("NullValue() IS NULL")).fails().withMessageContaining("IS");
        MdxAssert.that(world, asked("NullValue(1)")).fails().withMessageContaining("NullValue");
    }

    // ---- 005 Val of a number and of an empty cell ---------------------------------------------------------------

    @Test
    void valOfANumberIsTheNumberAndOfAnEmptyCellIsEmpty(World world) {
        value(world, "Val(12.5)", 12.5);
        value(world, "Val([Measures].[X])", 36);
        assertThatMdx(world.run(asked("Val([Measures].[Nil])"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("Val(NULL)"))).cell(on("Measures", "Asked")).isEmpty();
    }

    // ---- 006 LastNonEmpty ----------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "LastNonEmpty([Y].[Y].[Y].Members, [Measures].[X])                       ; 2023",
            "LastNonEmpty({[Y].[Y].[2022], [Y].[Y].[2024]}, [Measures].[X])           ; 2022",
            "LastNonEmpty([Y].[Y].[Y].Members, [Measures].[InBerlin])                ; 2022",
            "LastNonEmpty(CrossJoin([Y].[Y].[Y].Members, {[City].[City].[Bern]}), [Measures].[X]) ; 2023" })
    void lastNonEmptyIsTheLastMemberWithAValue(String call, String expected, World world) {
        value(world, call + ".Name", expected);
    }

    @Test
    void lastNonEmptyOfNothingIsTheNullMemberAndLeavesTheContextAlone(World world) {
        assertThatMdx(world.run(asked("LastNonEmpty({[Y].[Y].[2024]}, [Measures].[X]).Name"))).cell(on("Measures", "Asked")).isEmpty();
        value(world, "IsEmpty(([Measures].[X], LastNonEmpty({[Y].[Y].[2024]}, [Measures].[X])))", true);
        // the caller's context: Y stays on its current member after the call
        value(world, "LastNonEmpty([Y].[Y].[Y].Members, [Measures].[X]).Name || \"/\" || [Y].[Y].CurrentMember.Name", "2023/All Y");
        assertThatMdx(world.run("WITH MEMBER [Measures].[L] AS 'LastNonEmpty([Y].[Y].[Y].Members, [Measures].[X]).Name' "
                + "SELECT {[Measures].[L], [Measures].[X]} ON 0, {[Y].[Y].[2022]} ON 1 FROM [Sales]"))
                .cell(on("Y", "2022"), on("Measures", "X")).hasValue(15);
    }

    // ---- 007/009/011 catalog functions over MDX ----------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Twice(21)                      ; 42",
            "Twice([Measures].[X])          ; 72",
            "Sum2(1, 2)                     ; 3",
            "Sum2([Measures].[X], 1)        ; 37",
            "[Measures].[FromFunction]      ; 72" })
    void aCatalogFunctionAnswersInTheCell(String call, double expected, World world) {
        value(world, call, expected);
    }

    @Test
    void aCatalogDateFunctionFindsAYearMember(World world) {
        value(world, "YearOf(Now())", "Y2024");
        value(world, "StrToMember(\"[Y].[Y].[\" || Mid(YearOf(Now()), 2) || \"]\").Name", "2024");
        var result = world.run("SELECT {[Measures].[X]} ON 0, {StrToMember(\"[Y].[Y].[\" || Mid(YearOf(Now()), 2) || \"]\")} ON 1 FROM [Sales]");
        assertThatMdx(result).rows().hasNames("2024");
        assertThatMdx(result).cell(on("Y", "2024"), on("Measures", "X")).isEmpty();
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, NON EMPTY {StrToMember(\"[Y].[Y].[\" || Mid(YearOf(Now()), 2) || \"]\"), [Y].[Y].[2023]} ON 1 FROM [Sales]")).rows().hasNames("2023");
    }

    @Test
    void anEmptyArgumentGivesAnEmptyCellWithoutACall(World world) {
        assertThatMdx(world.run(asked("Twice([Measures].[Nil])"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("Sum2([Measures].[Nil], 1)"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("Sum2(1, [Measures].[Nil])"))).cell(on("Measures", "Asked")).isEmpty();
        var def = new FunctionDef("F", ValueKind.NUMERIC, new ArrayList<>(List.of(ValueKind.NUMERIC)), a -> 1, null);
        Assertions.assertThrows(UnsupportedOperationException.class, () -> def.parameters().add(ValueKind.STRING));
        Assertions.assertThrows(FindingException.class,
                () -> Olap.catalog("Broken").function("NoBody", ValueKind.NUMERIC, List.of(), null).cube("C", c -> c.measure("M")).build());
    }

    // ---- 008 what the body sees -------------------------------------------------------------------------------------------

    @Test
    void theMetadataAndTheKindsOfACatalogFunction(World world) {
        value(world, "Kinds(1, 1 = 1, Now())", "Double/Boolean/LocalDateTime");
        value(world, "Kinds(NULL, 1 = 1, Now())", "null/Boolean/LocalDateTime");
        value(world, "Shout(\"hi\")", "hi!");
        assertThatMdx(world.run(asked("Shout(NULL)"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("Boom(1)"))).cell(on("Measures", "Asked")).hasErrorContaining("the body says no");
    }

    @Test
    void theMetadataOfACatalogFunction(World world) {
        var def = new FunctionDef("Kinds", ValueKind.STRING, List.of(ValueKind.INTEGER, ValueKind.BOOLEAN, ValueKind.DATE), a -> "", null);
        var metaData = new LambdaFunctionDefinition(def).getFunctionMetaData();
        Assertions.assertEquals("Kinds", metaData.operationAtom().name());
        Assertions.assertFalse(metaData.description().isBlank());
        Assertions.assertEquals(FunctionInterface.STRING, metaData.functionInterface());
        Assertions.assertEquals(FunctionInterface.NUMERIC,
                FunctionInterface.derivedFrom(metaData.parameters()[0].dataType()));
        Assertions.assertEquals(DataType.LOGICAL, metaData.parameters()[1].dataType());
        Assertions.assertEquals(DataType.DATE_TIME, metaData.parameters()[2].dataType());
        Assertions.assertEquals(Optional.of("arg1"), metaData.parameters()[0].name());
        Assertions.assertEquals(Optional.of("arg3"), metaData.parameters()[2].name());
        var described = new LambdaFunctionDefinition(
                new FunctionDef("D", ValueKind.NUMERIC, List.of(), a -> 1, "doubles")).getFunctionMetaData();
        Assertions.assertEquals("doubles", described.description());
    }

    // ---- 010 the binder ----------------------------------------------------------------------------------------------------

    @Test
    void aCatalogWithoutFunctionsUsesTheSharedServiceItself() {
        var shared = StandardFunctions.standard();
        try (World plain = World.of(Olap.catalog("Plain").cube("C", c -> c.measure("M")).build()).functions(shared)) {
            Assertions.assertSame(shared, plain.context().getFunctionService());
        }
        try (World own = World.of(Olap.catalog("Own").function("Twice", x -> x * 2).cube("C", c -> c.measure("M")).build()).functions(shared)) {
            Assertions.assertNotSame(shared, own.context().getFunctionService());
            Assertions.assertInstanceOf(LayeredFunctionService.class, own.context().getFunctionService());
        }
    }

    // ---- 011 a catalog function named like a built-in, wrong arity, in a description's MDX ---------------------------------

    @Test
    void theCatalogFunctionWinsAtHomeAndTheBuiltInElsewhere(World world) {
        value(world, "Sum(1)", 1000);
        value(world, "Sum({[Y].[Y].[2022]}, [Measures].[X])", 15);   // the built-in form with two arguments still resolves
        MdxAssert.that(world, asked("Twice(1, 2)")).fails().withMessageContaining("Twice");
        MdxAssert.that(world, asked("Twice()")).fails().withMessageContaining("Twice");
        try (World other = World.of(Olap.catalog("Other").cube("C", c -> c.measure("M")).build(), s -> s.fact("C").value("M", 1).add())) {
            MdxAssert.that(other, "WITH MEMBER [Measures].[A] AS 'Twice(1)' SELECT {[Measures].[A]} ON 0 FROM [C]").fails().withMessageContaining("Twice");
            assertThatMdx(other.run("WITH MEMBER [Measures].[A] AS 'Sum({[Measures].[M]})' SELECT {[Measures].[A]} ON 0 FROM [C]")).cell(on("Measures", "A")).hasValue(1);
        }
        assertThatMdx(world.run("SELECT {[Measures].[FromFunction]} ON 0 FROM [Sales]")).cell(on("Measures", "FromFunction")).hasValue(72);
        names(world, "[Loud]", "Berlin", "Bern", "Bonn");
    }
}
