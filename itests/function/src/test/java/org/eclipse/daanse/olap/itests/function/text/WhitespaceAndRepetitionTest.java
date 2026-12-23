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
package org.eclipse.daanse.olap.itests.function.text;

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
 * VBA (rule 3): Trim, LTrim and RTrim take only spaces off the ends, inner ones, tabs, line breaks
 * and the no-break space stay; Space(n) is n spaces; String(n, text) is n times the first character, a
 * number read as its text as SSAS does; StrReverse turns the text round and keeps a surrogate pair whole.
 */
class WhitespaceAndRepetitionTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("Parent").level("Child")))
                    .measure("X")
                    .calculatedMember("Nil", "IIf(1 = 0, \"x\", NULL)", m -> m.hierarchy("[Measures]")))
            .build(), store -> store
                    .fact("Sales").at("H", "p", "Alpha Beta").value("X", 1).add()
                    .fact("Sales").at("H", "p", "Beta").value("X", 2).add()
                    .fact("Sales").at("H", "p", "gamma").value("X", 4).add()
                    .fact("Sales").at("H", "p", "aBc").value("X", 8).add()
                    .fact("Sales").at("H", "q", "Abe").value("X", 16).add()
                    .fact("Sales").at("H", "q", "xyz").value("X", 32).add()));

    private static final String CHILDREN = "[H].[H].[Child].Members";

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

    private static void error(World world, String formula, String part) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasErrorContaining(part);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Trim(\"  a b  \")                    ; a b",
            "LTrim(\"  x\")                       ; x",
            "RTrim(\"x  \")                       ; x",
            "Space(3)                               ; '   '",
            "Space(0)                               ; ''",
            "String(3, \"xy\")                    ; xxx",
            "String(0, \"x\")                     ; ''",
            // a number is read as its text, first character -- as SSAS does; VBA reads a character code
            "String(3, 65)                          ; 666",
            "String(3, 32)                          ; 333",
            "String(8, -5)                          ; --------",
            "String(2, Cast(-1 AS String))          ; --",
            "StrReverse(\"abc\")                  ; cba",
            "StrReverse(\"\")                     ; ''" })
    void whitespaceAndRepetition(String call, String expected, World world) {
        value(world, call, expected);
    }

    /** A tab, a no-break space or a line break at the end stays: only spaces come off. */
    @Test
    void onlySpacesComeOff(World world) {
        value(world, "Len(Trim(Chr(9) || \" a\"))", 3);
        value(world, "Len(Trim(ChrW(160) || \"x \"))", 2);
        value(world, "Len(Trim(Chr(10) || \"x\"))", 2);
    }

    /** StrReverse keeps a surrogate pair whole. */
    @Test
    void strReverseKeepsASurrogatePairWhole(World world) {
        // a is followed by U+1F600, written as its two surrogates; reversed, the pair must stay in order
        value(world, "StrReverse(\"a\" || ChrW(55357) || ChrW(56832))", "\uD83D\uDE00a");
    }
}
