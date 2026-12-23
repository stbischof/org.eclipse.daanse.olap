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
 * Percentile at the edges: nought is the minimum, a hundred the maximum, and so is anything outside; over
 * one element every percentage gives its value; an empty percentage is empty; and a percentage given as an
 * expression is worked out first.
 *
 * <pre>
 * P: p1 > {c1 10, c2 20, c3 30}, p2 > {c4 40}
 * </pre>
 */
class PercentileAtTheEdgesTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("P", d -> d.hierarchy(h -> h.allMember("All P").level("Parent").level("Child"))).measure("X"))
            .build(), store -> store
                    .fact("Sales").at("P", "p1", "c1").value("X", 10).add()
                    .fact("Sales").at("P", "p1", "c2").value("X", 20).add()
                    .fact("Sales").at("P", "p1", "c3").value("X", 30).add()
                    .fact("Sales").at("P", "p2", "c4").value("X", 40).add()));

    private static final String THREE = "[P].[P].[p1].Children";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    /** Nought is the minimum, a hundred the maximum, and anything outside is the one or the other. */
    @Test
    void noughtAndAHundredAndBeyond(World world) {
        assertThatMdx(world.run(asked("Percentile(" + THREE + ", [Measures].[X], 0)"))).cell(on("Measures", "Asked")).hasNumberCloseTo(10, 1e-9);
        assertThatMdx(world.run(asked("Percentile(" + THREE + ", [Measures].[X], 100)"))).cell(on("Measures", "Asked")).hasNumberCloseTo(30, 1e-9);
        assertThatMdx(world.run(asked("Percentile(" + THREE + ", [Measures].[X], -5)"))).cell(on("Measures", "Asked")).hasNumberCloseTo(10, 1e-9);
        assertThatMdx(world.run(asked("Percentile(" + THREE + ", [Measures].[X], 150)"))).cell(on("Measures", "Asked")).hasNumberCloseTo(30, 1e-9);
    }

    /** Over one element, every percentage gives its value. */
    @Test
    void overOneElementEveryPercentageGivesItsValue(World world) {
        for (String p : new String[] { "0", "37", "100" }) {
            assertThatMdx(world.run(asked("Percentile([P].[P].[p2].Children, [Measures].[X], " + p + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(40, 1e-9);
        }
    }

    /** An empty percentage is empty; a percentage as an expression is worked out first. */
    @Test
    void anEmptyPercentageAndAnExpression(World world) {
        assertThatMdx(world.run(asked("Percentile(" + THREE + ", [Measures].[X], NULL)"))).cell(on("Measures", "Asked")).isEmpty();
        // 100 / 7 * 2 = 28.57 per cent: rank (3 - 1) * 0.2857 + 1 = 1.571, so 10 + (20 - 10) * 0.571
        assertThatMdx(world.run(asked("Percentile(" + THREE + ", [Measures].[X], 100 / 7 * 2)"))).cell(on("Measures", "Asked")).hasNumberCloseTo(15.714285714, 1e-6);
    }
}
