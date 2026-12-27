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
package org.eclipse.daanse.olap.itests.common.solveorder;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.Locale;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A cell carries the format of the member whose formula gives its value, in both solve order modes.
 *
 * <pre>
 * H: a (x 8, y 2), b (x 2, y 1)
 * cube:  [x over y] = x / y, solve order 10, format 0.0%
 * query: [Q] = a - b, solve order 5, format #,##0.00
 * </pre>
 *
 * ABSOLUTE: the measure (10) wins, (8 - 2) / (2 - 1) = 6 in its format, 600.0%. SCOPED: the query's member is
 * worked out after every formula of the cube, 4 - 2 = 2 is its value, so its format: 2.00 -- not 200.0%.
 */
class TheFormatOfTheMemberThatGivesTheValueTest {

    static World world() {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                        .measure("x").measure("y")
                        .calculatedMember("x over y", "[Measures].[x] / [Measures].[y]",
                                m -> m.solveOrder(10).formatString("0.0%")))
                .build(), store -> store
                        .fact("Sales").at("H", "a").value("x", 8).value("y", 2).add()
                        .fact("Sales").at("H", "b").value("x", 2).value("y", 1).add());
    }

    static final String MDX = "WITH MEMBER [H].[H].[Q] AS '[H].[H].[a] - [H].[H].[b]', SOLVE_ORDER = 5,"
            + " FORMAT_STRING = '#,##0.00' SELECT {[Measures].[x over y]} ON 0, {[H].[H].[Q]} ON 1 FROM [Sales]";

    @Test
    void underAbsoluteTheMeasureGivesValueAndFormat() {
        try (World world = world()) {
            assertThatMdx(world.run(MDX, Locale.US)).cell(on("H", "Q"), on("Measures", "x over y")).hasValue(6.0)
                    .isFormattedAs("600.0%");
        }
    }

    @Test
    void underScopedTheQueryMemberGivesValueAndFormat() {
        try (World world = world().config("solveOrderMode", "SCOPED")) {
            assertThatMdx(world.run(MDX, Locale.US)).cell(on("H", "Q"), on("Measures", "x over y")).hasValue(2.0)
                    .isFormattedAs("2.00");
        }
    }
}
