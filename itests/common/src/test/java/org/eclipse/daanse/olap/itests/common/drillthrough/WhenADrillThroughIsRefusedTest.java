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
package org.eclipse.daanse.olap.itests.common.drillthrough;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * When a drill-through is refused, and that the refusal says why.
 *
 * <p>A context may have the whole of it switched off, and then no cell has rows a client may see -- not
 * even one whose facts are plainly there. Switched on, the same cells answer, including one under a slicer
 * that names a set.
 */
class WhenADrillThroughIsRefusedTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .measure("Amount"))
            .build();

    private static World world(boolean allowed) {
        World world = World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "A").value("Amount", 1).add()
                .fact("Sales").at("Geo", "B").value("Amount", 2).add());
        return world.config("enableDrillThrough", String.valueOf(allowed));
    }

    private static Cell cell(World world, String mdx) {
        Connection connection = world.connection();
        return connection.execute(connection.parseQuery(mdx)).getCell(new int[] { 0 });
    }

    /** Switched on, a cell whose facts are there has rows, and as many as there are facts. */
    @Test
    void switchedOnACellHasItsRows() {
        try (World world = world(true)) {
            Cell all = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");

            assertThat(all.canDrillThrough()).isTrue();
            assertThat(all.getDrillThroughCount()).isEqualTo(2);
        }
    }

    /** Switched on, a cell under a slicer naming a set has rows too. */
    @Test
    void switchedOnACellUnderASetSlicerHasItsRows() {
        try (World world = world(true)) {
            Cell both = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                    + "WHERE {[Geo].[Geo].[A], [Geo].[Geo].[B]}");

            assertThat(both.canDrillThrough()).isTrue();
            assertThat(both.getDrillThroughCount()).isEqualTo(2);
        }
    }

    /** Switched off, the same cell says it has no rows a client may see. */
    @Test
    void switchedOffTheSameCellSaysItHasNone() {
        try (World world = world(false)) {
            Cell all = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");

            assertThat(all.canDrillThrough()).isFalse();
            assertThat(all.getDrillThroughCount()).isEqualTo(-1);
        }
    }

    /** Switched off, asking for the rows anyway is refused. */
    @Test
    void switchedOffAskingForThemIsRefused() {
        try (World world = world(false)) {
            Cell all = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");

            assertThatThrownBy(() -> all.drillThroughInternal(0, 0, List.of(), false, null))
                    .isInstanceOf(RuntimeException.class);
        }
    }
}
