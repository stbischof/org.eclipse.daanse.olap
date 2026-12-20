/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.itests.common.context;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * In a virtual cube a measure standing at a hierarchy its own cube does not know is either empty or the value
 * at the All member, and one setting of the context decides which.
 *
 * <pre>
 * cube   knows        measure   value
 * A      Goods        Sold      7 at g1
 * B      Channel      Kept      9 at Web
 * </pre>
 */
class AMeasureAtAHierarchyItsCubeDoesNotKnowTest {

    static final CatalogDef TWO_CUBES = Olap.catalog("Shop")
            .dimension("Goods", d -> d.hierarchy(h -> h.level("Item")))
            .dimension("Channel", d -> d.hierarchy(h -> h.level("Channel")))
            .cube("A", c -> c.dimension("Goods").measure("Sold"))
            .cube("B", c -> c.dimension("Channel").measure("Kept"))
            .virtualCube("Both", v -> v.cube("A", false).cube("B", false).dimension("Goods").dimension("Channel")
                    .measure("A", "Sold").measure("B", "Kept"))
            .build();

    private static QueryOutcome atTheItem(boolean ignore) {
        try (World world = World.of(TWO_CUBES, store -> store
                .fact("A").at("Goods", "g1").value("Sold", 7).add()
                .fact("B").at("Channel", "Web").value("Kept", 9).add())
                .config("ignoreMeasureForNonJoiningDimension", ignore)) {
            return world.run("SELECT {[Measures].[Sold], [Measures].[Kept]} ON 0, "
                    + "[Goods].[Goods].[Item].Members ON 1 FROM [Both]");
        }
    }

    @Nested
    class WhenTheMeasureKnowsTheHierarchyOfTheRow {

        @Test
        void itShowsItsValueWhicheverWayTheSettingStands() {
            assertThatMdx(atTheItem(true)).rows().hasNames("g1");
            assertThatMdx(atTheItem(true)).cell("g1", "Sold").hasValue(7);
            assertThatMdx(atTheItem(false)).cell("g1", "Sold").hasValue(7);
        }
    }

    @Nested
    class WhenTheMeasureComesFromTheCubeWithoutThatHierarchy {

        // The setting does not reach a plain cell: the measure of the other cube does not vary by Goods, and off its
        // default member the cell is empty either way. What the setting decides is whether a member or tuple value and
        // an aggregate leave such a measure out. The value at the all member is ignoreUnrelatedDimensions' business.
        @Test
        void theCellIsEmptyWhicheverWayTheSettingStands() {
            assertThatMdx(atTheItem(true)).cell("g1", "Kept").isEmpty();
            assertThatMdx(atTheItem(false)).cell("g1", "Kept").isEmpty();
        }
    }
}
