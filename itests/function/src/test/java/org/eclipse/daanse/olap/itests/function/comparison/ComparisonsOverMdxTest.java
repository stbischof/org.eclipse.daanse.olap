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
package org.eclipse.daanse.olap.itests.function.comparison;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.Map;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The six comparisons over numbers, over empty cells (empty counts as nought, two empties as two
 * noughts), over the special values of IEEE 754, over texts (ordinal, case-sensitive; an empty text cell
 * counts as ""), and how they bind against ||, arithmetic and AND/OR.
 *
 * <pre>
 * H: a (X 5, Code "x"), b (no facts, Code empty)
 * </pre>
 */
class ComparisonsOverMdxTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H", l -> l.property("Code", ValueKind.STRING))))
                    .measure("X"))
            .build(), store -> {
                store.members("H").addPath(MemberSpec.of("a").properties(Map.of("Code", "x"))).addPath(MemberSpec.of("b"));
                store.fact("Sales").at("H", "a").value("X", 5).add();
            }));

    private static final String EMPTY = "([Measures].[X], [H].[H].[b])";
    private static final String FIVE = "([Measures].[X], [H].[H].[a])";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    private static void truth(World world, String formula, boolean expected) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    /** Two numbers: left smaller, equal, larger, also when one side is a sum of decimals. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1 = 2 | false", "1 <> 2 | true", "1 < 2 | true", "1 <= 2 | true", "1 > 2 | false", "1 >= 2 | false",
            "2 = 2 | true", "2 <> 2 | false", "2 < 2 | false", "2 <= 2 | true", "2 > 2 | false", "2 >= 2 | true",
            "3 = 2 | false", "3 <> 2 | true", "3 < 2 | false", "3 <= 2 | false", "3 > 2 | true", "3 >= 2 | true",
            "1 = 0.5 + 0.5 | true", "1 > 0.5 + 0.5 | false", "1 <= 0.5 + 0.5 | true", "1 <> 0.5 + 0.5 | false",
            "[H].[H].[a].Level.Ordinal = 1.0 | true", "[H].[H].[a].Level.Ordinal < 1.5 | true" })
    void twoNumbers(String call, boolean expected, World world) {
        truth(world, call, expected);
    }

    /** An empty cell counts as nought on either side; two empty cells are two noughts. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "EMPTY = 0 | true", "EMPTY >= 0 | true", "EMPTY <= 0 | true", "EMPTY <> 0 | false", "EMPTY > 0 | false", "EMPTY < 0 | false",
            "0 = EMPTY | true", "0 <> EMPTY | false", "0 < EMPTY | false", "5 > EMPTY | true", "FIVE > EMPTY | true",
            "EMPTY > -1 | true", "EMPTY < 1 | true",
            "EMPTY = EMPTY | true", "EMPTY <> EMPTY | false", "EMPTY >= EMPTY | true", "EMPTY <= EMPTY | true", "EMPTY > EMPTY | false", "EMPTY < EMPTY | false" })
    void anEmptyCellCountsAsNought(String call, boolean expected, World world) {
        truth(world, call.replace("EMPTY", EMPTY).replace("FIVE", FIVE), expected);
    }

    /** IsEmpty stays the way to tell an empty cell from nought. */
    @Test
    void isEmptyTellsThemApart(World world) {
        truth(world, "IsEmpty(" + EMPTY + ")", true);
        truth(world, "IsEmpty(0)", false);
    }

    /** IEEE 754: infinity equals itself and orders as a value; every comparison with NaN is false; 0.0 and -0.0 are equal. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "(1 / 0) = (1 / 0) | true", "(1 / 0) <> (1 / 0) | false", "(1 / 0) > 1000000 | true", "(-1 / 0) < -1000000 | true", "(-1 / 0) < (1 / 0) | true",
            "(0 / 0) = (0 / 0) | false", "(0 / 0) <> 1 | false", "(0 / 0) < 1 | false", "(0 / 0) >= 1 | false", "1 > (0 / 0) | false",
            "0.0 = -0.0 | true", "0.0 <> -0.0 | false", "0.0 >= -0.0 | true", "-0.0 < 0.0 | false", "-0.0 <= 0.0 | true" })
    void specialValues(String call, boolean expected, World world) {
        truth(world, call, expected);
    }

    /** Texts: ordinal by code point, case-sensitive; "" is a value and smaller than any other text. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"a\" = \"A\" | false", "\"a\" <> \"A\" | true", "\"B\" < \"a\" | true", "\"a\" > \"B\" | true", "\"ab\" = \"ab\" | true",
            "\"ab\" <> \"ac\" | true", "\"\" = \"\" | true", "\"\" < \"a\" | true", "\"\" <= \"\" | true", "\"a\" >= \"\" | true", "\"\" > \"a\" | false" })
    void texts(String call, boolean expected, World world) {
        truth(world, call, expected);
    }

    /** An empty text cell counts as "". */
    @Test
    void anEmptyTextCellCountsAsTheEmptyText(World world) {
        truth(world, "[H].[H].[b].Properties(\"Code\") = \"\"", true);
        truth(world, "[H].[H].[b].Properties(\"Code\") <> \"\"", false);
        truth(world, "[H].[H].[b].Properties(\"Code\") < \"x\"", true);
        truth(world, "[H].[H].[a].Properties(\"Code\") = \"x\"", true);
    }

    /** || binds tighter than a comparison, arithmetic tighter than a comparison, a comparison tighter than AND/OR. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "\"ab\" = \"a\" || \"b\" ; true", "1 + 1 = 2 ; true", "2 * 3 > 5 ; true", "1 = 1 AND 2 = 3 ; false", "1 = 1 OR 2 = 3 ; true",
            "1 = 2 OR 2 = 2 AND 3 = 3 ; true", "NOT 1 = 2 ; true" })
    void binding(String call, boolean expected, World world) {
        truth(world, call, expected);
    }

    /** Two texts take the text variant, two numbers the number variant, a member its cell value; a number against a text compares by the order of their kinds, every number first (as SSAS). */
    @Test
    void theVariantChosen(World world) {
        truth(world, "\"10\" < \"9\"", true);
        truth(world, "10 < 9", false);
        truth(world, "[Measures].[X] = 5", true);
        truth(world, "[H].[H].[a] = 5", true);
        truth(world, "1 = \"one\"", false);
        truth(world, "1 < \"one\"", true);
        truth(world, "[Measures].[X] > \"3\"", false);
    }

    /**
     * Two dates compare in time, as Analysis Services answers CDate("2024-03-05") > CDate("2024-03-01") with true
     * no operator took two dates before.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CDate(\"2024-03-05\") > CDate(\"2024-03-01\") | true", "CDate(\"2024-03-05\") < CDate(\"2024-03-01\") | false",
            "CDate(\"2024-03-05\") = CDate(\"2024-03-05\") | true", "CDate(\"2024-03-05\") <> CDate(\"2024-03-05\") | false",
            "CDate(\"2024-03-05\") >= CDate(\"2024-03-05 12:00\") | false", "CDate(\"2024-03-05\") <= CDate(\"2024-03-05\") | true" })
    void twoDates(String call, boolean expected, World world) {
        truth(world, call, expected);
    }
}
