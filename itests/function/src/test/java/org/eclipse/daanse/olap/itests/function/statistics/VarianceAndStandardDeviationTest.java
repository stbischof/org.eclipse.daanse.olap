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
package org.eclipse.daanse.olap.itests.function.statistics;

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
 * Var and Stdev divide by n - 1, VarP and StdevP by n; empty cells do not count; one value gives nought for
 * the population forms and NaN for the sample forms; without a second argument the current measure is
 * taken; and the aliases Variance, VarianceP, Stddev and StddevP give the same.
 *
 * <pre>
 * 2, 4, 4, 4, 5, 5, 7, 9 and one empty child:  VarP 4, StdevP 2, Var 32/7, Stdev sqrt(32/7)
 * </pre>
 */
class VarianceAndStandardDeviationTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("P", d -> d.hierarchy(h -> h.allMember("All P").level("Parent").level("Child"))).measure("X"))
            .build(), store -> {
                store.members("P").add("p", "c9");
                int[] values = { 2, 4, 4, 4, 5, 5, 7, 9 };
                for (int i = 0; i < values.length; i++) {
                    store.fact("Sales").at("P", "p", "c" + (i + 1)).value("X", values[i]).add();
                }
            }));

    private static final String ALL = "[P].[P].[p].Children";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    /** The four functions and their aliases over the known values, the empty child left out. */
    @ParameterizedTest
    @CsvSource({ "VarP, 4", "Variance P, 4", "StdevP, 2", "StddevP, 2", "Var, 4.571428571428571", "Variance, 4.571428571428571",
            "Stdev, 2.138089935299395", "Stddev, 2.138089935299395" })
    void overTheKnownValues(String function, double expected, World world) {
        assertThatMdx(world.run(asked(function.replace(" ", "") + "(" + ALL + ", [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(expected, 1e-9);
    }

    /** One value: nought for the population forms, NaN for the sample forms. */
    @Test
    void oneValue(World world) {
        assertThatMdx(world.run(asked("VarP({[P].[P].[p].[c1]}, [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(0, 1e-9);
        assertThatMdx(world.run(asked("StdevP({[P].[P].[p].[c1]}, [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(0, 1e-9);
        assertThatMdx(world.run(asked("Var({[P].[P].[p].[c1]}, [Measures].[X])"))).cell(on("Measures", "Asked")).hasValue(Double.NaN);
        assertThatMdx(world.run(asked("Stdev({[P].[P].[p].[c1]}, [Measures].[X])"))).cell(on("Measures", "Asked")).hasValue(Double.NaN);
    }

    /** Without a second argument, the current measure. */
    @Test
    void withoutASecondArgumentTheCurrentMeasure(World world) {
        String mdx = "WITH MEMBER [P].[P].[Spread] AS 'StdevP(" + ALL + ")' SELECT {[Measures].[X]} ON 0, {[P].[P].[Spread]} ON 1 FROM [Sales]";

        assertThatMdx(world.run(mdx)).cell(on("P", "Spread"), on("Measures", "X")).hasNumberCloseTo(2, 1e-9);
    }
}
