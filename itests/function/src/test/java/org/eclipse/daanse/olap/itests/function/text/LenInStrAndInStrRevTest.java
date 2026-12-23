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
 * Len counts the characters; InStr gives the one-based position of the first hit from the start (no hit nought, an
 * empty search text the start); InStrRev the position of the last hit that ends by the start, without a start over
 * the whole text. Compare 0 is the binary compare and minds the case, 1 does not, and without a mode InStr
 * compares as text unless the switch caseSensitiveMdxInstr is on, as Analysis Services answers (InStr(1, "Jena",
 * "E", 0) is 0, InStr("Jena", "E") 2).
 */
class LenInStrAndInStrRevTest {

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
    @CsvSource(delimiter = '|', value = {
            "Len(\"\")                          | 0",
            "Len(\"a b\")                       | 3",
            "InStr(\"Hello\", \"l\")          | 3",
            "InStr(4, \"Hello\", \"l\")       | 4",
            "InStr(\"Hello\", \"z\")          | 0",
            "InStr(\"\", \"l\")               | 0",
            "InStr(\"Hello\", \"\")           | 1",
            "InStr(3, \"Hello\", \"\")        | 3",
            "InStr(1, \"Hello\", \"L\", 0)    | 0",
            "InStr(1, \"Hello\", \"L\", 1)    | 3",
            "InStr(\"Hello\", \"L\")          | 3",
            "InStrRev(\"Hello\", \"l\")       | 4",
            "InStrRev(\"Hello\", \"l\", 3)    | 3",
            "InStrRev(\"Hello\", \"l\", 2)    | 0",
            "InStrRev(\"Hello\", \"l\", -1)   | 4",
            "InStrRev(\"Hello\", \"l\", -1, 0)| 4" })
    void measuringAText(String call, int expected, World world) {
        value(world, call, expected);
    }

    /** A start of nought, or below minus one, is an error cell with a message. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = { "InStr(0, \"Hello\", \"l\") | InStr", "InStr(-2, \"Hello\", \"l\") | InStr",
            "InStrRev(\"Hello\", \"l\", 0) | InStrRev" })
    void aBadStart(String call, String function, World world) {
        error(world, call, function);
    }

    /** As filters, exactly the fitting members stay, in hierarchy order. */
    @Test
    void asFilters(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter(" + CHILDREN + ", InStr(LCase([H].[H].CurrentMember.Name), \"ab\") <> 0) ON 1 FROM [Sales]"))
                .rows().hasNames("aBc", "Abe");
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter(" + CHILDREN + ", Len([H].[H].CurrentMember.Name) = 3) ON 1 FROM [Sales]"))
                .rows().hasNames("aBc", "Abe", "xyz");
    }
}
