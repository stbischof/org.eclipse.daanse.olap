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
 * Replace with three to six arguments: all or count occurrences are replaced, not overlapping, from the
 * left; an empty search text or a count of nought leaves the text; the start follows VBA and gives the
 * text from the start on; a start behind the end gives the empty text.
 */
class ReplaceTest {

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
            "Replace(\"xyzxyz\", \"x\", \"a\")              | ayzayz",
            "Replace(\"aaa\", \"aa\", \"b\")                 | ba",
            "Replace(\"xyzxyz\", \"x\", \"a\", 1, 1)        | ayzxyz",
            "Replace(\"xyzxyz\", \"\", \"a\")               | xyzxyz",
            "Replace(\"xyzxyz\", \"x\", \"a\", 1, 0)        | xyzxyz",
            "Replace(\"xyzxyz\", \"x\", \"a\", 2)           | yzayz",
            "Replace(\"xyzxyz\", \"x\", \"a\", 7)           | ''",
            "Replace(\"xyzxyz\", \"x\", \"a\", 1, -1, 0)    | ayzayz" })
    void byArity(String call, String expected, World world) {
        value(world, call, expected);
    }

    /** The result is a text: it concatenates, and it has a length. */
    @Test
    void theResultIsAText(World world) {
        value(world, "Replace(\"xyz\", \"x\", \"a\") || \"!\"", "ayz!");
        value(world, "Len(Replace(\"xyz\", \"x\", \"ab\"))", 4);
    }
}
