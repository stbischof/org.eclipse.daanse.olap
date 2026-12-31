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

import java.io.PrintWriter;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Parameters of a query and of the catalog: defaults, set values, their types, references and the text a
 * query writes back.
 *
 * <pre>
 * Product (All): Tea, Mug      Store (All): S1, S2      Amount: Tea/S1 10, Mug/S2 7
 * catalog parameters: Rate NUMERIC 2 (modifiable), Fixed STRING 'abc' (not modifiable)
 * </pre>
 */
class QueryParameterTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                    .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("Store")))
                    .measure("Amount"))
            .cube("Plain", c -> c.dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("Store"))).measure("Amount"))
            .parameter("Rate", ValueKind.NUMERIC, "2", true)
            .parameter("Fixed", ValueKind.STRING, "'abc'", false)
            .parameter("Twice", ValueKind.NUMERIC, "[Measures].[Amount] * 2", true)
            .parameter("TeaAmount", ValueKind.NUMERIC, "([Measures].[Amount], [Product].[Product].[Tea])", true)
            .memberParameter("Chosen", "[Product].[Product]", "[Product].[Product].[Mug]", true)
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Product", "Tea").at("Store", "S1").value("Amount", 10).add()
                .fact("Sales").at("Product", "Mug").at("Store", "S2").value("Amount", 7).add()
                .fact("Plain").at("Store", "S1").value("Amount", 1).add());
    }

    static Object first(Result result) {
        Cell cell = result.getCell(new int[result.getAxes().length]);
        return cell.isNull() ? null : cell.getValue();
    }

    static Parameter parameter(Query query, String name) {
        return Arrays.stream(query.getParameters()).filter(p -> p.getName().equals(name)).findFirst().orElseThrow();
    }

    // ---- 001 the state of a query parameter ---------------------------------------------------------------------

    @Test
    void eachExecutionUsesTheCurrentStateOfTheParameter() {
        try (World world = shop()) {
            Connection connection = world.connection();
            Query query = (Query) connection.parseStatement(
                    "WITH MEMBER [Measures].[X] AS 'Parameter(\"P\", NUMERIC, 5) * 2' SELECT {[Measures].[X]} ON 0 FROM [Sales]");
            Parameter p = parameter(query, "P");
            assertThat(p.isSet()).isFalse();
            assertThat(first(connection.execute(query))).isEqualTo(10.0);
            p.setValue(3);
            assertThat(p.isSet()).isTrue();
            // the value the parameter holds now; 3 set as a whole number times 2 is the whole number 6
            assertThat(((Number) first(connection.execute(query))).doubleValue()).isEqualTo(6.0);
            p.setValue(null);
            assertThat(p.isSet()).as("set, to null").isTrue();
            assertThat(first(connection.execute(query))).isNull();
            p.unsetValue();
            assertThat(p.isSet()).isFalse();
            assertThat(first(connection.execute(query))).isEqualTo(10.0);
        }
    }

    // ---- 002 defaults that are expressions ----------------------------------------------------------------------

    @Test
    void anUnsetParameterEvaluatesItsDefaultAndNullIsEmpty() {
        try (World world = shop()) {
            Connection connection = world.connection();
            Query query = (Query) connection.parseStatement("WITH MEMBER [Measures].[N] AS 'Parameter(\"A\", NUMERIC, 1 + 2) * Parameter(\"B\", NUMERIC, ParamRef(\"A\") + 1)' "
                    + "MEMBER [Measures].[S] AS 'Len(Parameter(\"T\", STRING, \"x\" || \"yz\"))' SELECT {[Measures].[N], [Measures].[S]} ON 0 FROM [Sales]");
            Result result = connection.execute(query);
            assertThat(result.getCell(new int[] { 0 }).getValue()).isEqualTo(12.0);
            assertThat(result.getCell(new int[] { 1 }).getValue()).isEqualTo(3);
            parameter(query, "T").setValue(null);
            parameter(query, "A").setValue(null);
            result = connection.execute(query);
            assertThat(result.getCell(new int[] { 0 }).isNull()).as("null times a number stays empty").isTrue();
            // Len of an empty text parameter is empty, not 0: text functions pass NULL through
            assertThat(result.getCell(new int[] { 1 }).isNull()).isTrue();
        }
    }

    // ---- 003 a member parameter -------------------------------------------------------------------------------

    @Test
    void aMemberParameterStandsAtItsDefaultOnTheAxisAndInTheSlicer() {
        try (World world = shop()) {
            var onAxis = world.run("SELECT {[Measures].[Amount]} ON 0, {Parameter(\"Who\", [Product].[Product], [Product].[Product].[Mug])} ON 1 FROM [Sales]");
            assertThat(onAxis.view().orElseThrow().axis(1).orElseThrow().uniqueNames()).containsExactly("[Product].[Product].[Mug]");
            var inSlicer = world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE Parameter(\"Who\", [Product].[Product], [Product].[Product].[Tea])");
            assertThat(inSlicer.view().orElseThrow().cells().get(0).value()).isEqualTo(10.0);
            var hierarchy = world.run("SELECT {[Measures].[Amount]} ON 0, {Parameter(\"Who\", [Product].[Product], [Product].[Product])} ON 1 FROM [Sales]");
            assertThat(hierarchy.view().orElseThrow().axis(1).orElseThrow().uniqueNames()).containsExactly("[Product].[Product].[All Product]");
        }
    }

    // ---- 004 a set parameter -----------------------------------------------------------------------------------

    @Test
    void aSetParameterShowsTheMembersItIsSetTo() {
        try (World world = shop()) {
            Connection connection = world.connection();
            Query query = (Query) connection.parseStatement(
                    "SELECT {[Measures].[Amount]} ON 0, Parameter(\"Set\", [Product].[Product], {}) ON 1 FROM [Sales]");
            Parameter set = parameter(query, "Set");
            var reader = world.reader();
            var sales = world.cube("Sales");
            set.setValue(List.of(
                    (Member) reader.lookupCompound(sales, Util.parseIdentifier("[Product].[Product].[Mug]"), true, DataType.MEMBER),
                    (Member) reader.lookupCompound(sales, Util.parseIdentifier("[Product].[Product].[All Product]"), true, DataType.MEMBER)));
            Result result = connection.execute(query);
            assertThat(result.getAxes()[1].getPositions().stream().map(p -> p.get(0).getName()).toList()).containsExactly("Mug", "All Product");
            assertThat(set.getValue()).isInstanceOf(List.class);
        }
    }

    // ---- 005 the type of a member parameter ------------------------------------------------------------------

    @Test
    void aDefaultFromOutsideTheParameterTypeIsRefused() {
        try (World world = shop()) {
            MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0, {Parameter(\"Who\", [Product].[Product], [Store].[Store].[S1])} ON 1 FROM [Sales]")
                    .fails().withMessageContaining("Who");
        }
    }

    /** A member parameter of the catalog takes a default of its hierarchy only, as Parameter in a query does. */
    @Test
    void aCatalogDefaultFromOutsideItsHierarchyIsRefused() {
        CatalogDef elsewhere = Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                        .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("Store")))
                        .measure("Amount"))
                .memberParameter("Elsewhere", "[Product].[Product]", "[Store].[Store].[S1]", true)
                .build();
        try (World world = World.of(elsewhere, store -> store
                .fact("Sales").at("Product", "Tea").at("Store", "S1").value("Amount", 10).add())) {
            MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE ParamRef(\"Elsewhere\")")
                    .fails().withMessageContaining("parameter 'Elsewhere' is a member of [Store].[Store]");
        }
    }

    // ---- 006 misuse of the function ---------------------------------------------------------------------------

    @Test
    void aMisusedParameterFailsWhenTheQueryIsResolved() {
        try (World world = shop()) {
            MdxAssert.that(world, "WITH MEMBER [Measures].[X] AS 'Parameter(\"P\", NUMERIC, 1) + Parameter(\"P\", NUMERIC, 2)' "
                    + "SELECT {[Measures].[X]} ON 0 FROM [Sales]").fails().withMessageContaining("more than once");
            MdxAssert.that(world, "WITH MEMBER [Measures].[X] AS 'Parameter(\"P\", 1)' SELECT {[Measures].[X]} ON 0 FROM [Sales]")
                    .fails().withMessageContaining("No function matches");
            MdxAssert.that(world, "WITH MEMBER [Measures].[X] AS 'Parameter(\"P\", NUMERIC, \"lots\")' SELECT {[Measures].[X]} ON 0 FROM [Sales]")
                    .fails().withMessageContaining("P").withMessageContaining("NUMERIC");
        }
    }

    // ---- 007 / 008 references -----------------------------------------------------------------------------------

    @Test
    void aReferenceFindsAParameterDefinedBeforeOrAfterItAndAnUnknownNameIsRefused() {
        try (World world = shop()) {
            var both = world.run("WITH MEMBER [Measures].[A] AS 'ParamRef(\"Late\") + 1' MEMBER [Measures].[B] AS 'Parameter(\"Late\", NUMERIC, 4)' "
                    + "SELECT {[Measures].[A], [Measures].[B]} ON 0 FROM [Sales]");
            assertThat(both.view().orElseThrow().cells().get(0).value()).isEqualTo(5.0);
            for (String unknown : List.of("Nowhere", "Password", "java.version")) {
                MdxAssert.that(world, "WITH MEMBER [Measures].[X] AS 'ParamRef(\"" + unknown + "\")' SELECT {[Measures].[X]} ON 0 FROM [Sales]")
                        .fails().withMessageContaining("Unknown parameter").withMessageContaining(unknown);
            }
        }
    }

    // ---- 010 / 011 catalog parameters ----------------------------------------------------------------------------

    @Test
    void aCatalogParameterGivesItsDefaultAndRefusesWhenItIsFixed() {
        try (World world = shop()) {
            var result = world.run("WITH MEMBER [Measures].[R] AS 'ParamRef(\"Rate\") * [Measures].[Amount]' MEMBER [Measures].[F] AS 'ParamRef(\"Fixed\")' "
                    + "SELECT {[Measures].[R], [Measures].[F]} ON 0 FROM [Sales]");
            assertThat(result.view().orElseThrow().cells().get(0).value()).isEqualTo(34.0);
            assertThat(result.view().orElseThrow().cells().get(1).value()).isEqualTo("abc");
            Parameter fixed = world.parameter("Fixed");
            assertThatThrownBy(() -> fixed.setValue("x")).hasMessageContaining("Fixed");
            assertThatThrownBy(fixed::unsetValue).hasMessageContaining("Fixed");
            Parameter rate = world.parameter("Rate");
            rate.setValue(3);
            assertThat(world.run("WITH MEMBER [Measures].[R] AS 'ParamRef(\"Rate\")' SELECT {[Measures].[R]} ON 0 FROM [Sales]")
                    .view().orElseThrow().cells().get(0).value()).isEqualTo(3);
            rate.unsetValue();
            assertThat(world.run("WITH MEMBER [Measures].[R] AS 'ParamRef(\"Rate\")' SELECT {[Measures].[R]} ON 0 FROM [Sales]")
                    .view().orElseThrow().cells().get(0).value()).isEqualTo((short) 2); // an integer literal is a Short, as Analysis Services types it
        }
    }

    /**
     * A default that names measures or hierarchies is worked out in the cube and the cell of each query: per
     * row in the cube that has them, refused naming what is missing in a cube that has not; a value set on
     * one connection holds on every other.
     */
    @Test
    void aCatalogDefaultIsWorkedOutInTheCubeAndCellOfTheQuery() {
        try (World world = shop()) {
            var perRow = world.run("WITH MEMBER [Measures].[T] AS 'ParamRef(\"Twice\")' "
                    + "SELECT {[Measures].[T]} ON 0, [Product].[Product].[Product].Members ON 1 FROM [Sales]");
            assertThat(perRow.view().orElseThrow().cells()).extracting(c -> c.value()).containsExactly(20.0, 14.0);
            assertThat(world.run("WITH MEMBER [Measures].[T] AS 'ParamRef(\"TeaAmount\")' SELECT {[Measures].[T]} ON 0 FROM [Sales]")
                    .view().orElseThrow().cells().get(0).value()).isEqualTo(10.0);
            var plain = world.run("WITH MEMBER [Measures].[T] AS 'ParamRef(\"TeaAmount\")' SELECT {[Measures].[T]} ON 0 FROM [Plain]");
            assertThat(plain.succeeded()).as(plain.toString()).isFalse();
            assertThat(plain.describeFailure()).contains("Product").contains("not found");

            Parameter rate = world.parameter("Rate");
            rate.setValue(5);
            var other = world.connection();
            var elsewhere = other.execute(other.parseQuery(
                    "WITH MEMBER [Measures].[R] AS 'ParamRef(\"Rate\")' SELECT {[Measures].[R]} ON 0 FROM [Sales]"));
            assertThat(first(elsewhere)).isEqualTo(5);
            rate.unsetValue();
        }
    }

    /**
     * A member parameter gives its member in the cube that has the hierarchy -- as a member, so a tuple reads the
     * cell there -- and fails the query in a cube without it, naming what is not found.
     */
    @Test
    void aMemberParameterGivesItsMemberInTheCubeThatHasTheHierarchy() {
        try (World world = shop()) {
            var named = world.run("WITH MEMBER [Measures].[Who] AS 'ParamRef(\"Chosen\").Name' "
                    + "MEMBER [Measures].[There] AS '([Measures].[Amount], ParamRef(\"Chosen\"))' "
                    + "SELECT {[Measures].[Who], [Measures].[There]} ON 0 FROM [Sales]");
            assertThat(named.view().orElseThrow().cells()).extracting(c -> c.value()).containsExactly("Mug", 7.0);
            var plain = world.run("WITH MEMBER [Measures].[Who] AS 'ParamRef(\"Chosen\").Name' SELECT {[Measures].[Who]} ON 0 FROM [Plain]");
            assertThat(plain.succeeded()).as(plain.toString()).isFalse();
            assertThat(plain.describeFailure()).contains("Product").contains("not found");
        }
    }

    // ---- 012 values from outside ----------------------------------------------------------------------------------

    @Test
    void aNumericParameterTakesNumbersAndRefusesDates() {
        try (World world = shop()) {
            Connection connection = world.connection();
            Query query = (Query) connection.parseStatement(
                    "WITH MEMBER [Measures].[X] AS 'Parameter(\"P\", NUMERIC, 5)' SELECT {[Measures].[X]} ON 0 FROM [Sales]");
            Parameter p = parameter(query, "P");
            for (Object number : List.of(7, 7L, 7.0f, new BigDecimal("7"), "7")) {
                p.setValue(number);
                assertThat(((Number) first(connection.execute(query))).doubleValue()).as(String.valueOf(number)).isEqualTo(7.0);
            }
            assertThatThrownBy(() -> p.setValue(LocalDate.of(2024, 1, 1))).hasMessageContaining("P").hasMessageContaining("NUMERIC");
        }
    }

    // ---- 013 the parameters of a query, written back ----------------------------------------------------------

    @Test
    void aQueryListsItsParametersInTextOrderAndWritesTheSetValueBack() {
        try (World world = shop()) {
            Query query = (Query) world.connection().parseStatement("WITH MEMBER [Measures].[X] AS 'Parameter(\"First\", NUMERIC, 1, \"the first\") + ParamRef(\"First\")' "
                    + "SELECT {[Measures].[X]} ON 0, {Parameter(\"Second\", [Product].[Product], [Product].[Product].[Tea])} ON 1 FROM [Sales]");
            assertThat(Arrays.stream(query.getParameters()).map(Parameter::getName).toList()).containsExactly("First", "Second");
            assertThat(parameter(query, "First").getDescription()).isEqualTo("the first");
            parameter(query, "First").setValue(9);
            StringWriter text = new StringWriter();
            query.unparse(new PrintWriter(text));
            assertThat(text.toString()).contains("Parameter(\"First\", NUMERIC, 9").contains("ParamRef(\"First\")");
        }
    }


    // ---- 009 the system parameters (the last step of the engine's search) -----------------------

    private static Object paramRef(World world, String name) {
        var result = world.run("WITH MEMBER [Measures].[P] AS 'ParamRef(\"" + name + "\")' SELECT {[Measures].[P]} ON 0 FROM [Sales]");
        return result.view().orElseThrow(() -> new AssertionError(result.failure().orElse(null))).cells().get(0).value();
    }

    @Test
    void aKeySetInTheConfigurationIsASystemParameterReadAsText() {
        try (World world = shop().config("Greeting", "hello").config("Answer", 42)) {
            assertThat(paramRef(world, "Greeting")).isEqualTo("hello");
            assertThat(paramRef(world, "Answer")).isEqualTo("42");
        }
    }

    @Test
    void aKeyThatIsNotSetIsNoParameterDespiteItsDefault() {
        try (World world = shop()) {
            MdxAssert.that(world, "WITH MEMBER [Measures].[P] AS 'ParamRef(\"iterationLimit\")' SELECT {[Measures].[P]} ON 0 FROM [Sales]")
                    .fails().withMessageContaining("Unknown parameter");
        }
    }

    @Test
    void aSystemParameterCannotBeSet() {
        try (World world = shop().config("Greeting", "hello")) {
            // set through the query, as a client does; the parameter itself only says it is not modifiable
            Query query = world.connection().parseQuery("SELECT FROM [Sales]");
            assertThatThrownBy(() -> query.setParameter("Greeting", "bye"))
                    .hasMessageContaining("Parameter 'Greeting' (defined at 'System' scope) is not modifiable");
        }
    }

    @Test
    void theCatalogParameterComesBeforeTheSystemParameterOfTheSameName() {
        try (World world = shop().config("Rate", 7)) {
            // an integer literal is a Short, as Analysis Services types it
            assertThat(paramRef(world, "Rate")).isEqualTo((short) 2);
        }
    }

    /**
     * A value a client sets through the query is read as the parameter's type: a number from its text, a text from
     * any value, a truth value from a number as MDX reads one, a date from its text, a member from its unique name;
     * a number that is none is refused naming the parameter.
     */
    @Test
    void aValueSetThroughTheQueryIsReadAsTheParametersType() {
        try (World world = shop()) {
            var connection = world.connection();
            Query numeric = connection.parseQuery("WITH MEMBER [Measures].[P] AS 'Parameter(\"N\", NUMERIC, 1)' SELECT {[Measures].[P]} ON 0 FROM [Sales]");
            numeric.setParameter("N", "12");
            assertThat(first(connection.execute(numeric))).isEqualTo(12);
            numeric.setParameter("N", "1.5");
            assertThat(first(connection.execute(numeric))).isEqualTo(1.5);
            assertThatThrownBy(() -> numeric.setParameter("N", List.of())).hasMessageContaining("'N'");

            Query text = connection.parseQuery("WITH MEMBER [Measures].[P] AS 'Parameter(\"S\", STRING, \"a\")' SELECT {[Measures].[P]} ON 0 FROM [Sales]");
            text.setParameter("S", 42);
            assertThat(first(connection.execute(text))).isEqualTo("42");

            Query member = connection.parseQuery("WITH MEMBER [Measures].[P] AS 'Parameter(\"M\", [Product].[Product], [Product].[Product].[Tea]).Name' SELECT {[Measures].[P]} ON 0 FROM [Sales]");
            member.setParameter("M", "[Product].[Product].[Mug]");
            assertThat(first(connection.execute(member))).isEqualTo("Mug");
        }
    }

    /**
     * A set from a list of unique names with the empty ones left out; and the query writes its parameters back as it
     * read them. No MDX form declares a truth-value parameter, so that branch of the
     * conversion is reached only from a catalog parameter.
     */
    @Test
    void aSetIsReadFromItsNamesAndTheQueryWritesItsParametersBack() {
        try (World world = shop()) {
            var connection = world.connection();
            Query set = connection.parseQuery("SELECT {[Measures].[Amount]} ON 0,"
                    + " Parameter(\"S\", [Product].[Product], {[Product].[Product].[Tea]}) ON 1 FROM [Sales]");
            set.setParameter("S", Arrays.asList("[Product].[Product].[Mug]", null, "[Product].[Product].[Tea]"));
            assertThat(connection.execute(set).getAxes()[1].getPositions()).hasSize(2);

            Query numeric = connection.parseQuery("WITH MEMBER [Measures].[P] AS 'Parameter(\"N\", NUMERIC, 1)' SELECT {[Measures].[P]} ON 0 FROM [Sales]");
            StringWriter text = new StringWriter();
            numeric.unparse(new PrintWriter(text));
            assertThat(text.toString()).contains("Parameter(\"N\", NUMERIC, 1)");
        }
    }
}
