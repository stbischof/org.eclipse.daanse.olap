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
package org.eclipse.daanse.olap.itests.common.slicer;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A slicer that names nothing leaves every cell empty, and a null member inside a set is left out.
 *
 * <pre>
 * Part   Mode   Kind   Amount        Mode   Amount
 * a      m1     k1        1          m1        3
 * b      m1     k2        2          m2        4
 * c      m2     k1        4
 * </pre>
 */
class EmptySlicerTest {

    private static final String A = "[Part].[Part].[a]";
    private static final String NOWHERE = "[Part].[Part].[All Part].Parent";
    private static final String MODES = "[Mode].[Mode].[Mode].Members";
    private static final String AMOUNT = "{[Measures].[Amount]}";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Part", d -> d.hierarchy(h -> h.level("Leaf")))
                    .dimension("Mode", d -> d.hierarchy(h -> h.level("Mode")))
                    .dimension("Kind", d -> d.hierarchy(h -> h.level("Kind")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Part", "a").at("Mode", "m1").at("Kind", "k1").value("Amount", 1).add()
                    .fact("Sales").at("Part", "b").at("Mode", "m1").at("Kind", "k2").value("Amount", 2).add()
                    .fact("Sales").at("Part", "c").at("Mode", "m2").at("Kind", "k1").value("Amount", 4).add()));

    private static QueryOutcome slicedBy(World world, String slicer) {
        return world.run("SELECT " + AMOUNT + " ON 0, " + MODES + " ON 1 FROM [Sales] WHERE " + slicer);
    }

    @Test
    void withoutASlicerEveryRowShowsItsFacts(World world) {
        QueryOutcome run = world.run("SELECT " + AMOUNT + " ON 0, " + MODES + " ON 1 FROM [Sales]");

        assertThatMdx(run).succeeded().rows().hasNames("m1", "m2");
        assertThatMdx(run).cell("m1", "Amount").hasValue(3);
        assertThatMdx(run).cell("m2", "Amount").hasValue(4);
    }

    @Test
    void anEnumerationWithoutElementsLeavesTheSlicerAxisWithoutAPosition(World world) {
        QueryOutcome run = slicedBy(world, "{}");

        assertThatMdx(run).succeeded().slicer().hasPositions(0);
        assertThatMdx(run).cell("m1", "Amount").isEmpty();
        assertThatMdx(run).cell("m2", "Amount").isEmpty();
    }

    @Test
    void aSetExpressionThatTurnsOutEmptyLeavesEveryCellEmpty(World world) {
        QueryOutcome run = slicedBy(world, "Filter([Kind].[Kind].[Kind].Members,"
                + " [Measures].[Amount] > 1000)");

        assertThatMdx(run).succeeded().slicer().hasPositions(0);
        assertThatMdx(run).cell("m1", "Amount").isEmpty();
        assertThatMdx(run).cell("m2", "Amount").isEmpty();
    }

    @Test
    void theMemberAboveTheAllMemberLeavesEveryCellEmpty(World world) {
        QueryOutcome run = slicedBy(world, NOWHERE);

        assertThatMdx(run).succeeded();
        assertThatMdx(run).cell("m1", "Amount").isEmpty();
        assertThatMdx(run).cell("m2", "Amount").isEmpty();
    }

    @Test
    void aNullMemberInsideASetIsLeftOutOfTheSlicerAxis(World world) {
        QueryOutcome run = slicedBy(world, "{" + A + ", " + NOWHERE + "}");

        assertThatMdx(run).succeeded().slicer().hasPositions(1).hasUniqueNames(A);
        assertThatMdx(run).cell("m1", "Amount").hasValue(1);
        assertThatMdx(run).cell("m2", "Amount").isEmpty();
    }

    @Nested
    class WhenTheSlicerIsTheLiteralNull {

        @Disabled("Expected: WHERE NULL names no member at all, so the slicer axis has no position and every"
                + " cell is empty. Today: the query fails while it is parsed, with \"Internal error: cannot"
                + " cast NULL\", because the filter axis makes a member out of whatever stands there.")
        @Test
        void everyCellIsEmpty(World world) {
            QueryOutcome run = slicedBy(world, "NULL");

            assertThatMdx(run).succeeded().slicer().hasPositions(0);
            assertThatMdx(run).cell("m1", "Amount").isEmpty();
        }
    }
}
