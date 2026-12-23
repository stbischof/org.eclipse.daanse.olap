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
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A text function given an empty cell or NULL gives NULL (rule 1), never a NullPointerException; the
 * text "NULL" of four letters is an ordinary text.
 */
class ATextFunctionOverNullTest {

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
    @ValueSource(strings = { "Len([Measures].[Nil])", "UCase([Measures].[Nil])", "LCase([Measures].[Nil])", "Trim([Measures].[Nil])",
            "LTrim([Measures].[Nil])", "RTrim([Measures].[Nil])", "StrReverse([Measures].[Nil])", "Asc([Measures].[Nil])",
            "Left([Measures].[Nil], 2)", "Right([Measures].[Nil], 2)", "Mid([Measures].[Nil], 1, 2)", "Space(IIf(1 = 0, 1, NULL))",
            "String(2, [Measures].[Nil])", "Replace([Measures].[Nil], \"a\", \"b\")", "StrComp([Measures].[Nil], \"a\")",
            "InStr(\"abc\", [Measures].[Nil])", "InStr([Measures].[Nil], \"a\")", "Len(NULL)", "UCase(NULL)" })
    void nullInGivesNullOut(String call, World world) {
        value(world, call, null);
    }

    /** The text "NULL" is an ordinary text. */
    @Test
    void theTextNullIsAText(World world) {
        value(world, "UCase(\"null\")", "NULL");
        value(world, "Len(\"NULL\")", 4);
    }
}
