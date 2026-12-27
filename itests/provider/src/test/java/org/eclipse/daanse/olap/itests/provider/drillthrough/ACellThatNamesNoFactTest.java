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
package org.eclipse.daanse.olap.itests.provider.drillthrough;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A cell whose measure names no facts -- a constant, worked out without reading anything -- and what a
 * drill-through may show for it.
 *
 * <p>Here the answer is always no, and for a reason of this way of holding a catalog rather than of the
 * rule: a source is asked for rows by cube <em>and</em> measure, and a cell over no facts names no measure
 * to ask with. What a stored measure answers is unaffected, also in a cube drawing on two others.
 *
 * <pre>
 * Sales    Product   Sold        Tea 10
 * Returns  Product   Returned    Tea 2
 * Net      draws on both;  Five = 5, a measure that reads nothing
 * </pre>
 */
class ACellThatNamesNoFactTest {

    private static final String FIVE_IN_THE_VIRTUAL_CUBE =
            "WITH MEMBER [Measures].[Five] AS 5 SELECT {[Measures].[Five]} ON 0 FROM [Net]";

    private static final String FIVE_IN_ONE_CUBE =
            "WITH MEMBER [Measures].[Five] AS 5 SELECT {[Measures].[Five]} ON 0 FROM [Sales]";

    private static World world(String mode) {
        World world = World.of(Olap.catalog("Shop")
                .dimension("Product", d -> d.hierarchy(h -> h.level("Product")))
                .cube("Sales", c -> c.dimension("Product").measure("Sold"))
                .cube("Returns", c -> c.dimension("Product").measure("Returned"))
                .virtualCube("Net", v -> v.cube("Sales").cube("Returns").dimension("Product")
                        .measure("Sales", "Sold").measure("Returns", "Returned"))
                .build(), store -> store
                        .fact("Sales").at("Product", "Tea").value("Sold", 10).add()
                        .fact("Returns").at("Product", "Tea").value("Returned", 2).add());
        return mode == null ? world : world.config("drillThroughOnAmbiguousVirtualCube", mode);
    }

    private static Cell onlyCellOf(World world, String mdx) {
        CellSet answer = world.connection().createStatement().executeQuery(mdx);
        return answer.getCell(List.of(0));
    }

    /**
     * A cube that draws on two others answers for a stored measure: the measure names the cube its facts
     * live in, and the rows are read there.
     */
    @Test
    void aCellOfAStoredMeasureIsDrillableInTheCubeDrawingOnTwo() {
        try (World world = world(null)) {
            assertThat(onlyCellOf(world, "SELECT {[Measures].[Sold]} ON 0 FROM [Net]").canDrillThrough()).isTrue();
            assertThat(onlyCellOf(world, "SELECT {[Measures].[Returned]} ON 0 FROM [Net]").canDrillThrough())
                    .isTrue();
        }
    }

    /**
     * A measure worked out by a formula reads no facts, and this way of holding a catalog is asked for rows
     * by cube <em>and</em> measure -- so there is nothing to ask, whatever the mode says. The relational way
     * can answer it, because there a cube alone names a table; the case for that lives with it.
     */
    @Test
    void aCellOverNoFactsHasNoRowsHereBecauseASourceIsAskedByMeasure() {
        try (World world = world(null)) {
            assertThat(onlyCellOf(world, FIVE_IN_ONE_CUBE).canDrillThrough()).isFalse();
            assertThat(onlyCellOf(world, FIVE_IN_THE_VIRTUAL_CUBE).canDrillThrough()).isFalse();
        }
        try (World world = world("FIRST_FACT_SET")) {
            assertThat(onlyCellOf(world, FIVE_IN_THE_VIRTUAL_CUBE).canDrillThrough()).isFalse();
        }
    }
}
