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
 * With caseSensitiveMdxInstr on, InStr does not find a lower-case search text in an upper-case name, and
 * a set filtered by it is empty, while LCase before it finds it again; compare = 1 (text compare) works in
 * InStr, InStrRev, StrComp and Replace as in VBA, without case; StrComp answers exactly -1, 0 or 1.
 */
class CaseInTextFunctionsTest {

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

    @Test
    void withTheSwitchOnInStrMindsTheCase() {
        try (World world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H"))).measure("X"))
                .build(), store -> store.fact("Sales").at("H", "ALPHA").value("X", 1).add()).config("caseSensitiveMdxInstr", true)) {
            value(world, "InStr(\"ALPHA\", \"ph\")", 0);
            value(world, "InStr(LCase(\"ALPHA\"), \"ph\")", 3);
            assertThatMdx(world.run("WITH SET S AS 'Filter([H].[H].[H].Members, InStr([H].[H].CurrentMember.Name, \"ph\") <> 0)' SELECT {[Measures].[X]} ON 0, S ON 1 FROM [Sales]"))
                    .rows().isEmpty();
            assertThatMdx(world.run("WITH SET S AS 'Filter([H].[H].[H].Members, InStr(LCase([H].[H].CurrentMember.Name), \"ph\") <> 0)' SELECT {[Measures].[X]} ON 0, S ON 1 FROM [Sales]"))
                    .rows().hasNames("ALPHA");
            // compare = 1 compares text, without case, whatever the switch says
            value(world, "InStr(1, \"ALPHA\", \"ph\", 1)", 3);
            value(world, "InStrRev(\"ALPHA\", \"a\", -1, 1)", 5);
            value(world, "StrComp(\"abc\", \"ABC\", 1)", 0);
            value(world, "Replace(\"ABC\", \"b\", \"x\", 1, -1, 1)", "AxC");
        }
    }

    /**
     * StrComp gives exactly -1, 0 or 1; without a mode it compares as text, as Analysis Services answers
     * (StrComp("a", "A") is 0, StrComp("a", "B") -1), VBA would compare binary.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "StrComp(\"a\", \"b\")        | -1",
            "StrComp(\"b\", \"a\")        | 1",
            "StrComp(\"a\", \"a\")        | 0",
            "StrComp(\"a\", \"c\")        | -1",
            "StrComp(\"a\", \"A\")        | 0",
            "StrComp(\"a\", \"B\")        | -1",
            "StrComp(\"a\", \"A\", 0)     | 1",
            "StrComp(\"a\", \"B\", 0)     | 1",
            "StrComp(\"a\", \"A\", 1)     | 0" })
    void strCompIsASign(String call, int expected, World world) {
        value(world, call, expected);
    }
}
