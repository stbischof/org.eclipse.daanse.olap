/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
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
 * + between two texts joins them, as Analysis Services does ("1" + "2" = "12", "a" + NULL = "a", NULL + "a" =
 * "a"); an action's caption and content are written this way. Two numbers still add.
 */
class TextPlusTextTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("Parent").level("Child")))
                    .measure("X"))
            .build(), store -> store
                    .fact("Sales").at("H", "q", "xyz").value("X", 32).add()));

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula.replace("'", "''")
                + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "\"a\" + \"b\"                         ; ab",
            "\"1\" + \"2\"                         ; 12",
            "[H].[H].[q].[xyz].Name + \"!\"         ; xyz!",
            "\"View \" + [H].[H].[q].Name + \"...\" ; View q...",
            "\"a\" + \"\"                          ; a",
            "\"a\" + NULL                          ; a",
            "NULL + \"a\"                          ; a" })
    void twoTextsAreJoined(String formula, String expected, World world) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    @Test
    void twoNumbersStillAdd(World world) {
        assertThatMdx(world.run(asked("1 + 2"))).cell(on("Measures", "Asked")).hasValue(3d);
    }
}
