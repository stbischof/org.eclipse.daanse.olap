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

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * In which context NON EMPTY and NonEmptyCrossJoin look for facts: the slicer, the other axis, a
 * calculated member that redirects, calculated members among the inputs.
 *
 * <pre>
 * Geo: All > Country > City   DE > Jena, Erfurt;  FR > Paris;  IT > Rome (no fact)
 * Time: All > Year > Quarter  2023 > Q1, Q2;  2024 > Q1, Q2      Product: Tea, Mug, Pen (no fact)
 * facts: Jena 2023.Q1 Tea 10 | Erfurt 2023.Q2 Mug 30 | Paris 2024.Q1 Tea 5 | Jena 2024.Q2 Mug 20
 * </pre>
 */
class NonEmptyContextTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year").level("Quarter")))
                    .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                    .measure("Amount").measure("Units")
                    .calculatedMember("Prev", "([Measures].[Amount], [Time].[Time].CurrentMember.PrevMember)", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("In2023", "([Measures].[Amount], [Time].[Time].[2023])", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("AtJena", "([Measures].[Amount], [Geo].[Geo].[DE].[Jena])", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("FirstQ", "([Measures].[Amount], [Time].[Time].CurrentMember.FirstChild)", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("LastQ", "([Measures].[Amount], [Time].[Time].CurrentMember.LastChild)", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("Lagged", "([Measures].[Amount], [Time].[Time].CurrentMember.Lag(1))", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("Ratio", "[Measures].[Amount] / [Measures].[Units]", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("Total", "Aggregate({[Geo].[Geo].[DE], [Geo].[Geo].[FR], [Geo].[Geo].[IT]})", m -> m.hierarchy("[Geo].[Geo]"))
                    .calculatedMember("Nothing", "Aggregate({[Geo].[Geo].[IT]})", m -> m.hierarchy("[Geo].[Geo]"))
                    .calculatedMember("Mid", "Avg({[Geo].[Geo].[DE].[Jena], [Geo].[Geo].[DE].[Erfurt]}, [Measures].[Amount])", m -> m.hierarchy("[Geo].[Geo]").parent("[Geo].[Geo].[DE]"))
                    .calculatedMember("MidSum", "Sum({[Geo].[Geo].[DE].[Jena], [Geo].[Geo].[DE].[Erfurt]}, [Measures].[Amount])", m -> m.hierarchy("[Geo].[Geo]").parent("[Geo].[Geo].[DE]"))
                    .calculatedMember("MidAgg", "Aggregate({[Geo].[Geo].[DE].[Jena], [Geo].[Geo].[DE].[Erfurt]})", m -> m.hierarchy("[Geo].[Geo]").parent("[Geo].[Geo].[DE]"))
                    .calculatedMember("BothYears", "Aggregate({[Time].[Time].[2023], [Time].[Time].[2024]})", m -> m.hierarchy("[Time].[Time]"))
                    .calculatedMember("Pairs", "Aggregate({([Time].[Time].[2023], [Product].[Product].[Tea]), ([Time].[Time].[2024], [Product].[Product].[Mug])})", m -> m.hierarchy("[Time].[Time]"))
                    .calculatedMember("Sum2", "[Time].[Time].[2023] + [Time].[Time].[2024]", m -> m.hierarchy("[Time].[Time]")))
            .build(), store -> {
                store.fact("Sales").at("Geo", "DE", "Jena").at("Time", "2023", "Q1").at("Product", "Tea").value("Amount", 10).value("Units", 1).add()
                        .fact("Sales").at("Geo", "DE", "Erfurt").at("Time", "2023", "Q2").at("Product", "Mug").value("Amount", 30).value("Units", 3).add()
                        .fact("Sales").at("Geo", "FR", "Paris").at("Time", "2024", "Q1").at("Product", "Tea").value("Amount", 5).value("Units", 1).add()
                        .fact("Sales").at("Geo", "DE", "Jena").at("Time", "2024", "Q2").at("Product", "Mug").value("Amount", 20).value("Units", 2).add();
                store.members("Geo").add("IT", "Rome");
                store.members("Product").add("Pen");
            }));

    private static final String CITIES = "[Geo].[Geo].[City].Members", COUNTRIES = "[Geo].[Geo].[Country].Members";
    private static final String YEARS = "[Time].[Time].[Year].Members", QUARTERS = "[Time].[Time].[Quarter].Members";
    private static final String JENA = "[Geo].[Geo].[DE].[Jena]", PARIS = "[Geo].[Geo].[FR].[Paris]";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    private static void value(World world, String formula, Object expected) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    private static String tuple(String... members) {
        return String.join(" / ", members);
    }

    // ---- 001 the slicer: ignored on an argument hierarchy, in force elsewhere; the other axis does not count ----

    @Test
    void theSlicerIsIgnoredOnAnArgumentHierarchyAndCountsElsewhere(World world) {
        String set = "NonEmptyCrossJoin(" + CITIES + ", " + YEARS + ")";
        // the slicer's member of Geo (an argument) does not narrow the check: every city with a fact somewhere counts
        String count = "WITH MEMBER [Measures].[N] AS 'Count(" + set + ")' SELECT {[Measures].[N]} ON 0 FROM [Sales] WHERE ";
        assertThatMdx(world.run(count + "[Geo].[Geo].[DE]")).cell(on("Measures", "N")).hasValue(4);
        assertThatMdx(world.run(count + "[Geo].[Geo].[IT]")).cell(on("Measures", "N")).hasValue(4);
        // the slicer's member of Product (no argument) narrows to the Tea facts
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales] WHERE [Product].[Product].[Tea]")).rows().hasUniqueNames(
                tuple(JENA, "[Time].[Time].[2023]"), tuple(PARIS, "[Time].[Time].[2024]"));
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales] WHERE [Product].[Product].[Pen]")).rows().isEmpty();
        // the other axis is not considered: the Pen column stays empty, the rows stay
        var pen = world.run("SELECT {[Product].[Product].[Pen]} ON 0, " + set + " ON 1 FROM [Sales]");
        assertThatMdx(pen).rows().hasSize(4);
        assertThatMdx(pen).cell(on("Geo", "Jena"), on("Time", "2023"), on("Product", "Pen")).isEmpty();
    }

    // ---- 002 a calculated slicer member built over NonEmptyCrossJoin: no endless recursion --------------------

    @Test
    void aCalculatedSlicerMemberOverNonEmptyCrossJoinEndsAndAggregates(World world) {
        String busy = "WITH MEMBER [Geo].[Geo].[Busy] AS 'Aggregate(Generate(NonEmptyCrossJoin(" + CITIES + ", {[Measures].[Amount]}), {[Geo].[Geo].CurrentMember}))' ";
        assertThatMdx(world.run(busy + "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Geo].[Geo].[Busy]")).cell(on("Measures", "Amount")).hasValue(65);
        String notRome = "WITH MEMBER [Geo].[Geo].[NotRome] AS 'Aggregate(Filter(Generate(NonEmptyCrossJoin(" + CITIES + ", {[Measures].[Amount]}), {[Geo].[Geo].CurrentMember}), [Geo].[Geo].CurrentMember.Name <> \"Rome\"))' ";
        assertThatMdx(world.run(notRome + "SELECT {[Measures].[Amount]} ON 0, " + YEARS + " ON 1 FROM [Sales] WHERE [Geo].[Geo].[NotRome]")).cell(on("Time", "2023"), on("Measures", "Amount")).hasValue(40);
        String matching = "WITH MEMBER [Geo].[Geo].[JOnly] AS 'Aggregate(Filter(Generate(NonEmptyCrossJoin(" + CITIES + ", {[Measures].[Amount]}), {[Geo].[Geo].CurrentMember}), [Geo].[Geo].CurrentMember.Name MATCHES \"J.*\"))' ";
        assertThatMdx(world.run(matching + "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Geo].[Geo].[JOnly]")).cell(on("Measures", "Amount")).hasValue(30);
        String notEmpty = "WITH MEMBER [Geo].[Geo].[WithFacts] AS 'Aggregate(Filter(" + CITIES + ", Not IsEmpty([Measures].[Amount])))' ";
        assertThatMdx(world.run(notEmpty + "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Geo].[Geo].[WithFacts]")).cell(on("Measures", "Amount")).hasValue(65);
        // a named set over NonEmptyCrossJoin is not evaluated in the context of the measure that uses it
        String named = "WITH SET [Live] AS 'NonEmptyCrossJoin(" + CITIES + ", {[Measures].[Amount]})' "
                + "MEMBER [Measures].[R] AS 'Rank([Geo].[Geo].CurrentMember, Generate([Live], {[Geo].[Geo].CurrentMember}))' ";
        var ranked = world.run(named + "SELECT {[Measures].[R]} ON 0, Filter(" + CITIES + ", [Measures].[R] > 0) ON 1 FROM [Sales]");
        assertThatMdx(ranked).rows().hasNames("Jena", "Erfurt", "Paris");
    }

    // ---- 004 a calculated measure redirects the time ---------------------------------------------------------------

    @Test
    void aRedirectedTimeIsCheckedInTheRedirectedContext(World world) {
        // Prev of 2024 is 2023 (40); 2023 has no previous year: dropped
        var prev = world.run("SELECT {[Measures].[Prev]} ON 0, NON EMPTY " + YEARS + " ON 1 FROM [Sales]");
        assertThatMdx(prev).rows().hasNames("2024");
        assertThatMdx(prev).cell(on("Time", "2024"), on("Measures", "Prev")).hasValue(40);
        // Rome has no fact of its own; AtJena redirects Geo, so every city stays with Jena's value
        var atJena = world.run("SELECT {[Measures].[AtJena]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales]");
        assertThatMdx(atJena).rows().hasSize(4);
        assertThatMdx(atJena).cell(on("Geo", "Rome"), on("Measures", "AtJena")).hasValue(30);
        // the same, whether the other period is in the slicer, on the other axis or in the crossjoin
        var sliced = world.run("SELECT {[Measures].[In2023]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales] WHERE [Time].[Time].[2024]");
        assertThatMdx(sliced).rows().hasNames("Jena", "Erfurt");
        var other = world.run("SELECT NON EMPTY CrossJoin({[Measures].[In2023]}, {[Time].[Time].[2024]}) ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales]");
        assertThatMdx(other).rows().hasNames("Jena", "Erfurt");
        // an empty numerator of a quotient is an empty cell, not an error
        assertThatMdx(world.run("SELECT {[Measures].[Ratio]} ON 0, {[Geo].[Geo].[IT].[Rome]} ON 1 FROM [Sales]")).cell(on("Geo", "Rome"), on("Measures", "Ratio")).isEmpty();
    }

    /**
     * The crossjoin form under NON EMPTY checks where the calculated measure reads: In2023 fixes the year 2023, so
     * the check goes there and keeps Jena and Erfurt -- the slicer form's answer, as Analysis Services decides by the
     * cell. The function NonEmptyCrossJoin checks the same way; Analysis Services checks the tuple's own facts there,
     * but clients send NONEMPTYCROSSJOIN with measures that redirect and rely on it. No calculated measure is
     * evaluated for the check.
     */
    @Test
    void bothCrossJoinFormsCheckWhereTheMeasureReads(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[In2023]} ON 0, NON EMPTY CrossJoin(" + CITIES + ", {[Time].[Time].[2024]}) ON 1 FROM [Sales]"))
                .rows().hasNames("Jena / 2024", "Erfurt / 2024");
        assertThatMdx(world.run("SELECT {[Measures].[In2023]} ON 0, NonEmptyCrossJoin(" + CITIES + ", {[Time].[Time].[2024]}) ON 1 FROM [Sales]"))
                .rows().hasNames("Jena / 2024", "Erfurt / 2024");
    }

    // ---- 007 an empty input, a wholly empty input ------------------------------------------------------------------

    @Test
    void anEmptyInputGivesAnEmptyResultWithoutError(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NonEmptyCrossJoin({}, " + YEARS + ") ON 1 FROM [Sales]")).rows().isEmpty();
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NonEmptyCrossJoin(" + YEARS + ", {}) ON 1 FROM [Sales]")).rows().isEmpty();
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NonEmptyCrossJoin({[Geo].[Geo].[IT]}, " + YEARS + ") ON 1 FROM [Sales]")).rows().isEmpty();
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY CrossJoin({[Geo].[Geo].[IT]}, " + YEARS + ") ON 1 FROM [Sales]")).rows().isEmpty();
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[Nothing]} ON 1 FROM [Sales]")).cell(on("Geo", "Nothing"), on("Measures", "Amount")).isEmpty();
        // a calculated Count(CrossJoin(..)) counts every member also under NON EMPTY
        var count = world.run("WITH MEMBER [Measures].[N] AS 'Count(CrossJoin(" + CITIES + ", " + YEARS + "))' SELECT NON EMPTY {[Measures].[N]} ON 0, NON EMPTY {[Geo].[Geo].[DE]} ON 1 FROM [Sales]");
        assertThatMdx(count).cell(on("Geo", "DE"), on("Measures", "N")).hasValue(8);
    }

    // ---- 008 / 011 calculated members among the inputs -----------------------------------------------------------------

    @Test
    void calculatedMembersStayWithTheirValueAndPlainOnesWithoutFactsGo(World world) {
        var result = world.run("SELECT {[Measures].[Amount]} ON 0, NonEmptyCrossJoin({[Geo].[Geo].[DE], [Geo].[Geo].[IT], [Geo].[Geo].[Total], [Geo].[Geo].[FR]}, {[Time].[Time].[2024]}) ON 1 FROM [Sales]");
        assertThatMdx(result).rows().hasUniqueNames(tuple("[Geo].[Geo].[DE]", "[Time].[Time].[2024]"), tuple("[Geo].[Geo].[Total]", "[Time].[Time].[2024]"), tuple("[Geo].[Geo].[FR]", "[Time].[Time].[2024]"));
        assertThatMdx(result).cell(on("Geo", "Total"), on("Time", "2024"), on("Measures", "Amount")).hasValue(25);
        var nothing = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY CrossJoin({[Geo].[Geo].[Nothing], [Geo].[Geo].[DE]}, {[Time].[Time].[2024]}) ON 1 FROM [Sales]");
        assertThatMdx(nothing).rows().hasSize(1);
    }

    @Test
    void aCalculatedMemberUnderARegularParentStaysInPlace(World world) {
        var result = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY CrossJoin({[Geo].[Geo].[DE].[Jena], [Geo].[Geo].[DE].[Mid], [Geo].[Geo].[IT].[Rome]}, {[Time].[Time].[2023]}) ON 1 FROM [Sales]");
        assertThatMdx(result).rows().hasUniqueNames(tuple(JENA, "[Time].[Time].[2023]"), tuple("[Geo].[Geo].[DE].[Mid]", "[Time].[Time].[2023]"));
        assertThatMdx(result).cell(on("Geo", "Mid"), on("Time", "2023"), on("Measures", "Amount")).hasValue(20);
        var sum = world.run("SELECT {[Measures].[Amount]} ON 0, NonEmptyCrossJoin({[Geo].[Geo].[DE].[MidSum], [Geo].[Geo].[IT].[Rome], [Geo].[Geo].[DE].[MidAgg], [Geo].[Geo].[DE].[Jena]}, {[Time].[Time].[2023]}) ON 1 FROM [Sales]");
        assertThatMdx(sum).rows().hasUniqueNames(tuple("[Geo].[Geo].[DE].[MidSum]", "[Time].[Time].[2023]"), tuple("[Geo].[Geo].[DE].[MidAgg]", "[Time].[Time].[2023]"), tuple(JENA, "[Time].[Time].[2023]"));
        // Mid aggregates Amount explicitly, so its Ratio is 20/20 = 1 and it is filtered out; MidAgg follows the measure
        var filtered = world.run("SELECT {[Measures].[Amount]} ON 0, Filter(NonEmptyCrossJoin({[Geo].[Geo].[DE].[Jena], [Geo].[Geo].[DE].[Mid], [Geo].[Geo].[DE].[MidAgg]}, {[Time].[Time].[2023]}), [Measures].[Ratio] > 5) ON 1 FROM [Sales]");
        assertThatMdx(filtered).rows().hasUniqueNames(tuple(JENA, "[Time].[Time].[2023]"), tuple("[Geo].[Geo].[DE].[MidAgg]", "[Time].[Time].[2023]"));
    }

    // ---- 010 the forms of the sets ----------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "[Geo].[Geo].[City].Members                                  ; [Time].[Time].[Year].Members           ; 4",
            "[Geo].[Geo].[DE].Children                                   ; [Time].[Time].[Year].Members           ; 3",
            "Descendants([Geo].[Geo].[All Geo], [Geo].[Geo].[City])     ; [Time].[Time].[Quarter].Members        ; 4",
            "Descendants([Geo].[Geo].[All Geo], 2)                      ; [Time].[Time].[Quarter].Members        ; 4",
            "{[Geo].[Geo].[DE].[Jena], [Geo].[Geo].[FR].[Paris]}         ; [Time].[Time].[Year].Members           ; 3",
            "{[Geo].[Geo].[DE], [Geo].[Geo].[DE].[Jena]}                 ; [Time].[Time].[Year].Members           ; 4",
            "{[Geo].[Geo].[All Geo]}                                     ; [Time].[Time].[Year].Members           ; 2",
            "{{[Geo].[Geo].[City].Members}}                              ; {{[Time].[Time].[Year].Members}}       ; 4",
            "[Geo].[Geo].[City].Members                                  ; {([Time].[Time].[2023], [Product].[Product].[Tea])} ; 1",
            "Filter([Geo].[Geo].[City].Members, [Measures].[Amount] > 10) ; [Time].[Time].[Year].Members           ; 3",
            "Filter([Geo].[Geo].[City].Members, 1 = 0)                   ; [Time].[Time].[Year].Members           ; 0",
            "CrossJoin([Geo].[Geo].[Country].Members, [Product].[Product].[Product].Members) ; [Time].[Time].[Year].Members ; 4" })
    void nonEmptyCrossJoinAndNonEmptyCrossJoinAgree(String left, String right, int expected, World world) {
        var function = world.run("SELECT {[Measures].[Amount]} ON 0, NonEmptyCrossJoin(" + left + ", " + right + ") ON 1 FROM [Sales]");
        var clause = world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY CrossJoin(" + left + ", " + right + ") ON 1 FROM [Sales]");
        assertThatMdx(function).rows().hasSize(expected);
        assertThatMdx(clause).rows().hasSize(expected);
    }

    @Test
    void namedSetsAndThreeHierarchies(World world) {
        var named = world.run("WITH SET [C] AS '" + CITIES + "' SET [Y] AS '" + YEARS + "' SELECT {[Measures].[Amount]} ON 0, NonEmptyCrossJoin([C], [Y]) ON 1 FROM [Sales]");
        assertThatMdx(named).rows().hasSize(4);
        var three = world.run("SELECT {[Measures].[Amount]} ON 0, NonEmptyCrossJoin(NonEmptyCrossJoin(" + COUNTRIES + ", " + YEARS + "), [Product].[Product].[Product].Members) ON 1 FROM [Sales]");
        assertThatMdx(three).rows().hasSize(4);
        assertThatMdx(three).rows().hasUniqueNames(
                tuple("[Geo].[Geo].[DE]", "[Time].[Time].[2023]", "[Product].[Product].[Tea]"), tuple("[Geo].[Geo].[DE]", "[Time].[Time].[2023]", "[Product].[Product].[Mug]"),
                tuple("[Geo].[Geo].[DE]", "[Time].[Time].[2024]", "[Product].[Product].[Mug]"), tuple("[Geo].[Geo].[FR]", "[Time].[Time].[2024]", "[Product].[Product].[Tea]"));
    }

    // ---- 012 the forms of the slicer ------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "[Time].[Time].[2023]                                        ; Jena,Erfurt",
            "[Time].[Time].[BothYears]                                   ; Jena,Erfurt,Paris",
            "[Time].[Time].[Pairs]                                       ; Jena",
            "([Time].[Time].[2024])                                      ; Jena,Paris",
            "[Time].[Time].[Sum2]                                        ; Jena,Erfurt,Paris",
            "{[Time].[Time].[2023].[Q1], [Time].[Time].[2024].[Q1]}      ; Jena,Paris",
            "{([Time].[Time].[2023], [Product].[Product].[Tea]), ([Time].[Time].[2024], [Product].[Product].[Mug])} ; Jena" })
    void aNonEmptySetUnderACalculatedOrSetSlicerSeesExactlyTheSlicersFacts(String slicer, String expected, World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales] WHERE " + slicer)).rows().hasNames(expected.split(","));
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, Filter(" + CITIES + ", Not IsEmpty([Measures].[Amount])) ON 1 FROM [Sales] WHERE " + slicer)).rows().hasNames(expected.split(","));
        assertThatMdx(world.run("WITH SET [Live] AS 'Filter(" + CITIES + ", Not IsEmpty([Measures].[Amount]))' SELECT {[Measures].[Amount]} ON 0, [Live] ON 1 FROM [Sales] WHERE " + slicer)).rows().hasNames(expected.split(","));
    }

    // ---- 013 several NON EMPTY axes, calculated measures fixing members of other hierarchies ---------------------------------

    @Test
    void theOtherAxisContextRulesTheEmptinessCheck(World world) {
        var both = world.run("SELECT NON EMPTY " + YEARS + " ON 0, NON EMPTY " + CITIES + " ON 1 FROM [Sales]");
        assertThatMdx(both).columns().hasNames("2023", "2024");
        assertThatMdx(both).rows().hasNames("Jena", "Erfurt", "Paris");
        var fixing = world.run("SELECT NON EMPTY {[Measures].[FirstQ], [Measures].[LastQ], [Measures].[Lagged]} ON 0, NON EMPTY " + YEARS + " ON 1 FROM [Sales] WHERE [Geo].[Geo].[DE].[Jena]");
        assertThatMdx(fixing).rows().hasNames("2023", "2024");
        assertThatMdx(fixing).cell(on("Time", "2023"), on("Measures", "FirstQ")).hasValue(10);
        assertThatMdx(fixing).cell(on("Time", "2024"), on("Measures", "LastQ")).hasValue(20);
        assertThatMdx(fixing).cell(on("Time", "2024"), on("Measures", "Lagged")).hasValue(10);
        // a complex query runs through: Hierarchize over a Union, a Rank filter, a sum member of negative solve order
        var complex = world.run("WITH MEMBER [Geo].[Geo].[SumDE] AS 'Aggregate({[Geo].[Geo].[DE].[Jena], [Geo].[Geo].[DE].[Erfurt]})', SOLVE_ORDER = -1 "
                + "MEMBER [Measures].[R] AS 'Rank([Geo].[Geo].CurrentMember, " + CITIES + ", [Measures].[Amount])' "
                + "SELECT NON EMPTY {[Measures].[Amount], [Measures].[R]} ON 0, "
                + "NON EMPTY Hierarchize(Union({[Geo].[Geo].[SumDE]}, Filter(" + CITIES + ", [Measures].[R] <= 2))) ON 1 FROM [Sales]");
        assertThatMdx(complex).rows().hasSize(3);
    }

}
