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

/**
 * Median, FirstQ, ThirdQ and Percentile leave empty values out and use the inclusive rank formula
 * (n - 1) * p + 1: the median of an odd count is the middle value, of an even count the mean of the two
 * middle ones; FirstQ({1, 2, 3, 4}) = 1.75 and ThirdQ = 3.25.
 *
 * <pre>
 * P: p > {c1 1 / 8, c2 2 / 6, c3 3 / 4, c4 4 / 2, c5 empty}   (X / Units)     Time: 2025 with facts, 2026 without
 * </pre>
 */
class MedianAndQuartilesTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("P", d -> d.hierarchy(h -> h.allMember("All P").level("Parent").level("Child")))
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year")))
                    .measure("X", m -> m.formatString("#,##0.00")).measure("Units"))
            .build(), store -> {
                int[] units = { 8, 6, 4, 2 };
                for (int i = 0; i < 4; i++) {
                    store.fact("Sales").at("P", "p", "c" + (i + 1)).at("Time", "2025").value("X", i + 1).value("Units", units[i]).add();
                }
                // declared after the facts, so that it comes last in the hierarchy's order
                store.members("P").add("p", "c5");
                store.members("Time").add("2026");
            }));

    private static final String FOUR = "[P].[P].[p].Children";
    private static final String THREE = "{[P].[P].[p].[c1], [P].[P].[p].[c2], [P].[P].[p].[c3]}";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    /** The median of an odd count is the middle value, of an even count the mean of the two middle ones. */
    @Test
    void theMedian(World world) {
        assertThatMdx(world.run(asked("Median(" + THREE + ", [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(2, 1e-9);
        assertThatMdx(world.run(asked("Median(" + FOUR + ", [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(2.5, 1e-9);
    }

    /** The quartiles by the inclusive rank formula, the same as Percentile at 25 and 75. */
    @Test
    void theQuartiles(World world) {
        assertThatMdx(world.run(asked("FirstQ(" + FOUR + ", [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(1.75, 1e-9);
        assertThatMdx(world.run(asked("ThirdQ(" + FOUR + ", [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(3.25, 1e-9);
        assertThatMdx(world.run(asked("Percentile(" + FOUR + ", [Measures].[X], 25)"))).cell(on("Measures", "Asked")).hasNumberCloseTo(1.75, 1e-9);
        assertThatMdx(world.run(asked("Percentile(" + FOUR + ", [Measures].[X], 75)"))).cell(on("Measures", "Asked")).hasNumberCloseTo(3.25, 1e-9);
    }

    /** A median member of the row hierarchy works per column, and the hierarchy's Members leave it out. */
    @Test
    void aMedianMemberOfTheRowHierarchyWorksPerColumn(World world) {
        String mdx = "WITH MEMBER [P].[P].[Med] AS 'Median(" + FOUR + ")' SELECT {[Measures].[X], [Measures].[Units]} ON 0, "
                + "{[P].[P].[Med]} ON 1 FROM [Sales]";
        assertThatMdx(world.run(mdx)).cell(on("P", "Med"), on("Measures", "X")).hasNumberCloseTo(2.5, 1e-9);
        assertThatMdx(world.run(mdx)).cell(on("P", "Med"), on("Measures", "Units")).hasNumberCloseTo(5, 1e-9);

        String members = "WITH MEMBER [P].[P].[Med] AS 'Median(" + FOUR + ")' SELECT {[Measures].[X]} ON 0, [P].[P].Members ON 1 FROM [Sales]";
        assertThatMdx(world.run(members)).rows().hasNames("All P", "p", "c1", "c2", "c3", "c4", "c5");
    }

    /** A year without facts: the median over its children is empty, not nought. */
    @Test
    void aYearWithoutFactsIsEmpty(World world) {
        String mdx = "WITH MEMBER [Measures].[Med] AS 'Median(" + FOUR + ", [Measures].[X])' SELECT {[Measures].[Med]} ON 0, [Time].[Time].[Year].Members ON 1 FROM [Sales]";

        assertThatMdx(world.run(mdx)).cell(on("Time", "2025"), on("Measures", "Med")).hasNumberCloseTo(2.5, 1e-9);
        assertThatMdx(world.run(mdx)).cell(on("Time", "2026"), on("Measures", "Med")).isEmpty();
    }
}
