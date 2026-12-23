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
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * VBA: Asc and AscW give the code of the first character (AscW beyond 255 too), AscB the low byte;
 * Asc("") is an error cell; Chr and ChrW give the UTF-16 character, ChrB the character of the byte; a
 * code outside 0..65535 or negative is an error cell.
 */
class CharactersAndCodesTest {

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
            "Asc(\"A\")                | 65",
            "Asc(\"Ab\")               | 65",
            "AscW(ChrW(4660))            | 4660",
            "AscB(ChrW(4660))            | 52",
            "Len(Chr(65))                | 1",
            "Asc(Chr(65))                | 65",
            "AscW(ChrW(4660))            | 4660",
            "AscW(ChrB(200))             | 200" })
    void codes(String call, int expected, World world) {
        value(world, call, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = { "Chr(65) | A", "ChrW(4660) | ሴ", "ChrB(200) | È" })
    void characters(String call, String expected, World world) {
        value(world, call, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = { "Asc(\"\") | Asc", "Chr(70000) | Chr", "Chr(-1) | Chr", "ChrW(-5) | ChrW", "ChrB(300) | ChrB" })
    void outsideTheDomain(String call, String function, World world) {
        error(world, call, function);
    }
}
