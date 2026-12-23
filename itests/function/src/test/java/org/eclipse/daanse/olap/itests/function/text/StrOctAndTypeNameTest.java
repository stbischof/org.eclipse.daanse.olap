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
 * VBA: Str puts a space before a number of nought or more and writes whole numbers without .0; Oct writes
 * the octal form, negative as two's complement, outside the int range an error cell; TypeName gives the
 * VBA names, never a Java class name. A numeric literal is a Double in this engine's MDX, so TypeName(42)
 * says Double; an Integer-typed value such as a length says Integer.
 */
class StrOctAndTypeNameTest {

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
            "Str(42)                  | 42",
            "Str(-1)                  | -1",
            "Str(1.5)                 | 1.5",
            "Oct(8)                   | 10",
            "Oct(-1)                  | 37777777777",
            "TypeName(1.5)            | Double",
            "TypeName(\"x\")        | String",
            "TypeName(1 = 1)          | Boolean",
            "TypeName(Now())          | Date",
            "TypeName(Len(\"ab\"))     | Integer",
            "TypeName(42)             | Short",
            "TypeName(40000)          | Integer",
            "TypeName(5000000000)     | Long",
            "TypeName(42.0)           | Double",
            "TypeName(IIf(1 = 0, \"x\", NULL)) | Null" })
    void describingAValue(String call, String expected, World world) {
        value(world, call, expected);
    }

    @Test
    void octOutsideTheIntRange(World world) {
        error(world, "Oct(4294967296)", "Oct");
    }
}
