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
 * Left, Right and Mid count from one: nought gives the empty text, the text's length or more the whole text;
 * Mid gives the length asked for or the rest, nothing from behind the end, and without a length the rest.
 */
class LeftRightAndMidTest {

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
            "Left(\"Hello\", 0)       | ''",
            "Left(\"Hello\", 5)       | Hello",
            "Left(\"Hello\", 9)       | Hello",
            "Left(\"Hello\", 2)       | He",
            "Left(\"\", 2)            | ''",
            "Right(\"Hello\", 0)      | ''",
            "Right(\"Hello\", 5)      | Hello",
            "Right(\"Hello\", 9)      | Hello",
            "Right(\"Hello\", 2)      | lo",
            "Right(\"\", 2)           | ''",
            "Mid(\"Hello\", 2, 3)     | ell",
            "Mid(\"Hello\", 2, 10)    | ello",
            "Mid(\"Hello\", 6, 1)     | ''",
            "Mid(\"Hello\", 2)        | ello",
            "Mid(\"Hello\", 1, 0)     | ''",
            // SSAS counts a start of nought or less as one; VBA raises an error there
            "Mid(\"Hello\", 0, 2)     | He",
            "Mid(\"Hello\", -3, 2)    | He",
            "Mid(\"Hello\", 0)        | Hello" })
    void aPartOfAText(String call, String expected, World world) {
        value(world, call, expected);
    }

    /** As a filter on the member's name, exactly the fitting members stay. */
    @Test
    void asAFilterOnTheName(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter(" + CHILDREN + ", Left([H].[H].CurrentMember.Name, 2) = \"Al\") ON 1 FROM [Sales]"))
                .rows().hasNames("Alpha Beta");
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter(" + CHILDREN + ", Mid([H].[H].CurrentMember.Name, 2, 2) = \"et\") ON 1 FROM [Sales]"))
                .rows().hasNames("Beta");
    }
}
