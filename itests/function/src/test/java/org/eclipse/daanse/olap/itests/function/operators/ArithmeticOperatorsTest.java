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
package org.eclipse.daanse.olap.itests.function.operators;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.result.Expect;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.SetAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The arithmetic operators: an empty operand beside a number counts as nought for + and -, a division
 * with an empty denominator follows the switch nullDenominatorProducesNull, precedence and the sign,
 * members and tuples as operands, * in a scalar context, and negative nought.
 *
 * <pre>
 * H: All > A (10), B (no facts)        [H].[Diff] = A - B        X, Y measures
 * </pre>
 */
class ArithmeticOperatorsTest {

    private static CatalogDef catalog() {
        return Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                        .measure("X").measure("Y")
                        .calculatedMember("Diff", "[H].[H].[A] - [H].[H].[B]", m -> m.hierarchy("[H].[H]"))
                        .calculatedMember("Prod", "[Measures].[X] * [Measures].[Y]", m -> m.hierarchy("[Measures]"))
                        .calculatedMember("ProdPlus", "([Measures].[X] * [Measures].[Y]) + 0", m -> m.hierarchy("[Measures]")))
                .build();
    }

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(catalog(), store -> {
        store.members("H").add("B");
        store.fact("Sales").at("H", "A").value("X", 10).value("Y", 3).add();
    }));

    private static final String EMPTY = "([Measures].[X], [H].[H].[B])";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    private static void value(World world, String formula, Object expected) {
        if (expected == null) {
            assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).isEmpty();
        } else {
            assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasValue(expected);
        }
    }

    /** + and -: an empty operand beside a number is nought; empty with empty stays empty. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "1 + NULL ; 1", "NULL - 1 ; -1", "NULL + 0 ; 0", "NULL + NULL ; ''", "NULL - NULL ; ''",
            "1 + EMPTY ; 1", "EMPTY - 1 ; -1", "EMPTY + EMPTY ; ''", "EMPTY + 0 ; 0" })
    void plusAndMinusWithAnEmptyOperand(String call, String expected, World world) {
        value(world, call.replace("EMPTY", EMPTY), expected.isEmpty() ? null : Double.valueOf(expected));
    }

    /** The result depends only on the hierarchies the operands do not fix themselves. */
    @Test
    void dependsOnlyOnWhatTheOperandsLeaveOpen(World world) {
        var result = world.run("WITH MEMBER [Measures].[Fixed] AS '([Measures].[X], [H].[H].[A]) + 1' SELECT {[Measures].[Fixed]} ON 0, [H].[H].[H].Members ON 1 FROM [Sales]");

        assertThatMdx(result).cell(on("H", "A"), on("Measures", "Fixed")).hasValue(11);
        assertThatMdx(result).cell(on("H", "B"), on("Measures", "Fixed")).hasValue(11);
    }

    /** With nullDenominatorProducesNull a division by an empty denominator is empty; by nought it stays infinite or NaN. */
    @Test
    void divisionByAnEmptyDenominatorFollowsTheSwitch() {
        try (World on = World.of(catalog(), store -> { store.members("H").add("B"); store.fact("Sales").at("H", "A").value("X", 10).value("Y", 3).add(); })
                .config("nullDenominatorProducesNull", true)) {
            value(on, "1 / " + EMPTY, null);
            assertThatMdx(on.run(asked("1 / 0"))).cell(on("Measures", "Asked")).hasValue(Double.POSITIVE_INFINITY);
            assertThatMdx(on.run(asked("0 / 0"))).cell(on("Measures", "Asked")).hasValue(Double.NaN);
        }
        try (World off = World.of(catalog(), store -> { store.members("H").add("B"); store.fact("Sales").at("H", "A").value("X", 10).value("Y", 3).add(); })
                .config("nullDenominatorProducesNull", false)) {
            assertThatMdx(off.run(asked("1 / " + EMPTY))).cell(on("Measures", "Asked")).hasValue(Double.POSITIVE_INFINITY);
        }
    }

    /** Precedence, left associativity, and a minus right behind an operator as the sign of the next operand. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = { "10 - 3 - 2 ; 5", "2 + 3 * 4 ; 14", "12 / 3 * 2 ; 8", "1 - -2 * 3 ; 7", "2.5 * 2 - 1 ; 4", "-(([H].[H].[A], [Measures].[X])) ; -10" })
    void precedenceAndSign(String call, double expected, World world) {
        value(world, call, expected);
    }

    /** Members and tuples as operands go in as their cell values; A - B with B empty shows A. */
    @Test
    void membersAndTuplesAsOperands(World world) {
        value(world, "[H].[H].[A] + 1", 11);
        value(world, "([Measures].[X], [H].[H].[A]) * 2", 20);
        var result = world.run("SELECT {[Measures].[X]} ON 0, {[H].[H].[Diff]} ON 1 FROM [Sales]");
        assertThatMdx(result).cell(on("H", "Diff"), on("Measures", "X")).hasValue(10);
    }

    /** * in a scalar context multiplies, bracketed, bare or extended by + 0; in a set context it is still CrossJoin. */
    @Test
    void starInAScalarContext(World world) {
        var result = world.run("SELECT {[Measures].[Prod], [Measures].[ProdPlus]} ON 0 FROM [Sales]");
        assertThatMdx(result).cell(on("Measures", "Prod")).hasValue(30);
        assertThatMdx(result).cell(on("Measures", "ProdPlus")).hasValue(30);
        value(world, "[Measures].[X] * [Measures].[Y]", 30);
        value(world, "Count({[H].[H].[A], [H].[H].[B]} * {[Measures].[X], [Measures].[Y]})", 4);   // a set context: still CrossJoin
    }

    /**
     * * is a cross join only when an operand is a set; two members or two tuples multiply, also where a set
     * would fit, as in a branch of IIf, which has a set form too. In Analysis Services
     * {@code IIf(1 > 0, 1, a * b)} is 1, {@code IIf(1 > 0, a * b, 1)} the product,
     * {@code Order(S, (t1) * (t2))} sorts by the product, and a member times a member on an axis is refused
     * as a number where a set is expected. Mondrian made a cross join of two members.
     */
    @Test
    void starBetweenTwoMembersOrTuplesMultiplies(World world) {
        value(world, "IIf(1 > 0, 1, [Measures].[X] * [Measures].[Y])", 1);
        value(world, "IIf(1 < 0, 1, [Measures].[X] * [Measures].[Y])", 30);
        value(world, "IIf(1 > 0, [Measures].[X] * [Measures].[Y], 1)", 30);
        value(world, "Count(Order({[H].[H].[A], [H].[H].[B]},"
                + " ([H].[H].[A], [Measures].[X]) * ([H].[H].[A], [Measures].[Y]), BASC))", 2);
        value(world, "Count({[H].[H].[A]} * {[Measures].[X], [Measures].[Y]})", 2);   // a set operand: CrossJoin
        value(world, "Count([H].[H].[H].Members * [Measures].[X])", 2);              // a set beside a member: CrossJoin
        SetAssert.thatSet(world, "[H].[H].[A] * [Measures].[X]").fails().withMessageContaining("is not a set");
    }

    /** Negative nought shows as 0 without a minus sign. */
    @ParameterizedTest
    @ValueSource(strings = { "-(0)", "0 - 0", "-1 * 0", "-0 / 5", "0 * -5" })
    void negativeNoughtShowsAsNought(String call, World world) {
        assertThatMdx(world.run(asked(call))).cell(on("Measures", "Asked")).matches(Expect.formatted("0"));
    }

    /** *: an empty factor makes the product empty, as in Analysis Services. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = { "NULL * 5 ; ''", "5 * NULL ; ''", "EMPTY * 5 ; ''", "NULL * NULL ; ''", "2 * 3 ; 6" })
    void anEmptyFactorMakesTheProductEmpty(String call, String expected, World world) {
        value(world, call.replace("EMPTY", EMPTY), expected.isEmpty() ? null : Double.valueOf(expected));
    }

    /**
     * /: an empty numerator gives empty, an empty denominator beside a number gives infinity with the sign of the
     * numerator (real SSAS: -2 / NULL = -INF), empty over empty stays empty.
     */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = { "NULL / 2 ; ''", "EMPTY / 2 ; ''", "2 / NULL ; Infinity", "-2 / NULL ; -Infinity",
            "-2 / EMPTY ; -Infinity", "NULL / NULL ; ''", "6 / 3 ; 2" })
    void anEmptyDenominatorGivesInfinityWithTheSignOfTheNumerator(String call, String expected, World world) {
        value(world, call.replace("EMPTY", EMPTY), expected.isEmpty() ? null : Double.valueOf(expected));
    }
}
