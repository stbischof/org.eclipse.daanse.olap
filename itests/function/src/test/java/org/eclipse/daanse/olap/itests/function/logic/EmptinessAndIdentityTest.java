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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.function.logic;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * IsEmpty and IS EMPTY, IS NULL, IS between elements, IN, the logical operators and the VBA checks.
 *
 * <pre>
 * P: p > {c1 10, c2 20, c3 (no facts)}        Q: All > {q1, q2}; [Q].[Calc] = 1
 * [Measures].[Seven] = 7        [Measures].[Boom] = an error cell (Mid with a negative length)
 * </pre>
 */
class EmptinessAndIdentityTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("P", d -> d.hierarchy(h -> h.allMember("All P").level("Parent").level("Child")))
                    .dimension("Q", d -> d.hierarchy(h -> h.allMember("All Q").level("Q")))
                    .measure("X")
                    .calculatedMember("Seven", "7", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("Boom", "Mid(\"a\", 1, -1)", m -> m.hierarchy("[Measures]"))   // an error cell: Mid with a negative length
                    .calculatedMember("Calc", "1", m -> m.hierarchy("[Q].[Q]")))
            .build(), store -> {
                store.members("P").add("p", "c3");
                store.fact("Sales").at("P", "p", "c1").at("Q", "q1").value("X", 10).add();
                store.fact("Sales").at("P", "p", "c2").at("Q", "q2").value("X", 20).add();
            }));

    private static final String C1 = "[P].[P].[p].[c1]", C3 = "[P].[P].[p].[c3]";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    private static void truth(World world, String formula, boolean expected) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    /** IsEmpty(x) and x IS EMPTY say the same: true for a cell without facts, NULL and a tuple with the null member. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "IsEmpty(([Measures].[X], C3))                 ; true",
            "IsEmpty(([Measures].[X], C1))                 ; false",
            "IsEmpty(Aggregate({C1}, [Measures].[X]))      ; false",
            "IsEmpty([Measures].[Seven])                   ; false",
            "IsEmpty(Count({}))                            ; false",
            "IsEmpty(\"\")                                 ; false" })
    void isEmptyInBothForms(String call, boolean expected, World world) {
        truth(world, call.replace("C1", C1).replace("C3", C3), expected);
    }

    /** The postfix form on a member. */
    @Test
    void isEmptyPostfixOnAMember(World world) {
        truth(world, "[Measures].[X] IS EMPTY", false);
    }

    /** IIf(IsEmpty(m), 5, m) replaces exactly the empty cells. */
    @Test
    void iifOverIsEmptyReplacesTheEmptyCells(World world) {
        var result = world.run("WITH MEMBER [Measures].[Filled] AS 'IIf(IsEmpty([Measures].[X]), 5, [Measures].[X])' "
                + "SELECT {[Measures].[Filled]} ON 0, [P].[P].[Child].Members ON 1 FROM [Sales]");

        assertThatMdx(result).cell(on("P", "c1"), on("Measures", "Filled")).hasValue(10);
        assertThatMdx(result).cell(on("P", "c3"), on("Measures", "Filled")).hasValue(5);
    }

    /** IS NULL is true exactly for the null member. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "[Q].[Q].[All Q].Parent IS NULL                 ; true",
            "[Q].[Q].[All Q].Parent.NextMember IS NULL      ; true",
            "[Q].[Q].[All Q] IS NULL                        ; false",
            "[Q].[Q].[Calc] IS NULL                         ; false",
            "[Q].[Q].CurrentMember IS NULL                  ; false",
            "[Q].[Q] IS NULL                                ; false" })
    void isNull(String call, boolean expected, World world) {
        truth(world, call, expected);
    }

    /** IS NULL on a visual total is false without a ClassCastException; on a level it is refused at resolution. */
    @Test
    void isNullOnATotalAndOnALevel(World world) {
        // solve order above the total's 99: the measure is worked out at the total, not the total over the measure
        assertThatMdx(world.run("WITH MEMBER [Measures].[Asked] AS '[P].[P].CurrentMember IS NULL', SOLVE_ORDER = 100 SELECT {[Measures].[Asked]} ON 0, "
                + "VisualTotals({[P].[P].[p], " + C1 + "}) ON 1 FROM [Sales]")).cell(on("P", "p"), on("Measures", "Asked")).hasValue(false);
        MdxAssert.that(world, asked("[P].[P].[Child] IS NULL")).fails();
    }

    /** IS between members, levels, hierarchies, dimensions and tuples; IN and NOT IN. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "C1 IS C1                                         ; true",
            "C1 IS C3                                         ; false",
            "C1.Level IS [P].[P].[Child]                      ; true",
            "C1.Level IS [P].[P].[Parent]                     ; false",
            "C1.Hierarchy IS [P].[P]                          ; true",
            "C1.Hierarchy IS [Q].[Q]                          ; false",
            "C1.Dimension IS [P]                              ; true",
            "C1.Dimension IS [Q]                              ; false",
            "(C1, [Q].[Q].[q1]) IS ([Q].[Q].[q1], C1)         ; true",
            "(C1, [Q].[Q].[q1]) IS (C1, [Q].[Q].[q2])         ; false",
            "C1 IN {C3, C1}                                   ; true",
            "C1 IN {C3}                                       ; false",
            "C1 IN {}                                         ; false",
            "C1 NOT IN {C3}                                   ; true" })
    void isAndIn(String call, boolean expected, World world) {
        truth(world, call.replace("C1", C1).replace("C3", C3), expected);
    }

    /** IS between texts or numbers is refused; m IS x filters like m IN {x}. */
    @Test
    void isRefusedForScalarsAndFiltersLikeIn(World world) {
        MdxAssert.that(world, asked("\"a\" IS \"a\"")).fails();
        MdxAssert.that(world, asked("1 IS 1")).fails();
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter([P].[P].[Child].Members, [P].[P].CurrentMember IS " + C1 + ") ON 1 FROM [Sales]")).rows().hasNames("c1");
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter([P].[P].[Child].Members, [P].[P].CurrentMember IN {" + C1 + "}) ON 1 FROM [Sales]")).rows().hasNames("c1");
    }

    /** AND, OR, XOR, NOT: the truth table, NULL as false, NOT NOT x = x, and the precedence NOT before AND before OR = XOR. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "1=1 AND 1=1 ; true", "1=1 AND 1=0 ; false", "1=0 OR 1=1 ; true", "1=0 OR 1=0 ; false",
            "1=1 XOR 1=0 ; true", "1=1 XOR 1=1 ; false", "NOT 1=0 ; true", "NOT NOT 1=1 ; true",
            "NOT 1=0 AND 1=0 ; false", "1=0 AND 1=0 OR 1=1 ; true", "1=1 OR 1=1 AND 1=0 ; true",
            "1=0 AND 1=0 XOR 1=1 ; true", "1=1 OR 1=1 XOR 1=1 ; false", "(1=1 OR 1=1) AND 1=0 ; false",
            "IsEmpty(NULL) AND 1=1 ; true", "([Measures].[X], C3) > 0 OR 1=1 ; true" })
    void logicalOperators(String call, boolean expected, World world) {
        truth(world, call.replace("C3", C3), expected);
    }

    /** The VBA checks over MDX. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "IsNull(([Measures].[X], C3))   ; true", "IsNull(NULL)                 ; true", "IsNull(1)                    ; false",
            "IsNumeric([Measures].[X])      ; true", "IsNumeric(\"12\")             ; true",
            "IsDate(Now())                  ; true", "IsDate(NULL)                 ; false",
            "IsDate(\"2024-03-01\")         ; true", "IsDate(\"25:30:00\")         ; false",
            "IsError([Measures].[Boom])     ; true", "IsError(1)                   ; false",
            "IsArray(1)                     ; false", "IsObject(1)                  ; false", "IsMissing(1)                 ; false" })
    void theVbaChecks(String call, boolean expected, World world) {
        truth(world, call.replace("C3", C3), expected);
    }
}
