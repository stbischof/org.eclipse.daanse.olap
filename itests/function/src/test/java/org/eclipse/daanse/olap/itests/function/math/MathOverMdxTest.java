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
package org.eclipse.daanse.olap.itests.function.math;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The math functions over MDX: Mod by VBA's rule with the divisor's sign, also beyond 2^31; the Excel
 * functions resolved, compiled and right, empty for an empty argument, NaN or infinite outside the domain
 * where the contract says so; the VBA functions right and empty for the untyped NULL, Cast(NULL AS
 * Numeric) or an empty cell; and outside the domain or at a VBA edge, VBA: an error cell for Log(0),
 * Log(-1) and Sqr(-1), halves rounded to the even number.
 */
class MathOverMdxTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H"))).measure("X")
                    .calculatedMember("Nil", "IIf(1 = 0, 1, NULL)", m -> m.hierarchy("[Measures]")))
            .build(), store -> store.fact("Sales").at("H", "a").value("X", 1).add()));

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    private static void close(World world, String formula, double expected) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasNumberCloseTo(expected, 1e-9);
    }

    private static void empty(World world, String formula) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).isEmpty();
    }

    private static void error(World world, String formula, String part) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasErrorContaining(part);
    }

    /** Mod: n - d * INT(n / d), with the divisor's sign, whole and fractional, beyond 2^31. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = { "Mod(10, 3) | 1", "Mod(-10, 3) | 2", "Mod(10, -3) | -2", "Mod(5.5, 2) | 1.5",
            "Mod(1e10, 3) | 1", "Mod(-1e10, 3) | 2" })
    void mod(String call, double expected, World world) {
        close(world, call, expected);
    }

    /** Mod: an empty operand is empty; a divisor of nought or a non-number is an error cell with a message. */
    @Test
    void modOutsideItsDomain(World world) {
        empty(world, "Mod([Measures].[Nil], 3)");
        empty(world, "Mod(10, [Measures].[Nil])");
        error(world, "Mod(1, 0)", "Mod");
        error(world, "Mod(\"a\", 3)", "Mod");
    }

    /** The Excel functions: a value each. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Pi()                | 3.141592653589793",
            "Power(2, 10)        | 1024",
            "Acos(1)             | 0",
            "Acosh(1)            | 0",
            "Asin(0)             | 0",
            "Asinh(0)            | 0",
            "Atan2(1, 1)         | 0.7853981633974483",
            "Atanh(0)            | 0",
            "Cosh(0)             | 1",
            "Sinh(0)             | 0",
            "Tanh(0)             | 0",
            "Degrees(Pi())       | 180",
            "Radians(180)        | 3.141592653589793",
            "Log10(1000)         | 3",
            "SqrtPi(1)           | 1.7724538509055159" })
    void anExcelFunctionResolvesAndIsRight(String call, double expected, World world) {
        close(world, call, expected);
    }

    /** The Excel functions with an empty argument are empty. */
    @ParameterizedTest
    @ValueSource(strings = { "Power([Measures].[Nil], 2)", "Power(2, [Measures].[Nil])", "Acos([Measures].[Nil])",
            "Acosh([Measures].[Nil])", "Asin([Measures].[Nil])", "Asinh([Measures].[Nil])", "Atan2([Measures].[Nil], 1)", "Atanh([Measures].[Nil])",
            "Cosh([Measures].[Nil])", "Sinh([Measures].[Nil])", "Tanh([Measures].[Nil])", "Degrees([Measures].[Nil])", "Radians([Measures].[Nil])",
            "Log10([Measures].[Nil])", "SqrtPi([Measures].[Nil])" })
    void anExcelFunctionOfNothingIsNothing(String call, World world) {
        empty(world, call);
    }

    /** Outside the domain: what the contract says -- NaN or infinite, and Atan2(0, 0) = 0. */
    @Test
    void anExcelFunctionOutsideItsDomain(World world) {
        assertThatMdx(world.run(asked("Power(-8, 1 / 3)"))).cell(on("Measures", "Asked")).hasValue(Double.NaN);
        assertThatMdx(world.run(asked("Acos(2)"))).cell(on("Measures", "Asked")).hasValue(Double.NaN);
        assertThatMdx(world.run(asked("Log10(0)"))).cell(on("Measures", "Asked")).hasValue(Double.NEGATIVE_INFINITY);
        close(world, "Atan2(0, 0)", 0);
    }

    /** The VBA functions: a value each, and empty for the three empty forms. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Exp(0)      | 1", "Abs(-3)     | 3", "Atn(0)      | 0", "Cos(0)      | 1", "Sin(0)      | 0", "Tan(0)      | 0",
            "Sqr(16)     | 4", "Log(1)      | 0", "Sgn(-7)     | -1", "Round(2.345, 2) | 2.34", "Round(2.4) | 2" })
    void aVbaFunctionResolvesAndIsRight(String call, double expected, World world) {
        close(world, call, expected);
    }

    @ParameterizedTest
    @ValueSource(strings = { "Exp", "Abs", "Atn", "Cos", "Sin", "Tan", "Sqr", "Log", "Sgn", "Round" })
    void aVbaFunctionOfNothingIsNothing(String function, World world) {
        empty(world, function + "(NULL)");
        empty(world, function + "(Cast(NULL AS Numeric))");
        empty(world, function + "([Measures].[Nil])");
    }

    /** Hex of nothing is nothing, Hex of a number its hex text; Round with an empty number of digits is empty. */
    @Test
    void hexAndRoundWithNothing(World world) {
        assertThatMdx(world.run(asked("Hex(255)"))).cell(on("Measures", "Asked")).hasValue("FF");
        empty(world, "Hex(NULL)");
        empty(world, "Hex([Measures].[Nil])");
        empty(world, "Round(2.5, NULL)");   // an empty number of digits (the untyped NULL converts to the integer parameter)
    }

    /** VBA at the edges: Log(0), Log(-1), Sqr(-1) are error cells; halves round to the even number. */
    @Test
    void vbaAtTheEdges(World world) {
        error(world, "Log(0)", "Log");
        error(world, "Log(-1)", "Log");
        error(world, "Sqr(-1)", "Sqr");
        close(world, "Round(2.5)", 2);
        close(world, "Round(-2.5)", -2);
        close(world, "Round(3.5)", 4);
        close(world, "Round(0.125, 2)", 0.12);
    }
}
