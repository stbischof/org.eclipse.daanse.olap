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
package org.eclipse.daanse.olap.itests.provider.core.cells;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Under a slicer that stands for a set, a cell is the roll-up of its measure over the slicer's members; a cell of that
 * roll-up not loaded yet leaves the roll-up not loaded, not a number. NonEmptyCrossJoin then reads every measure of a
 * tuple without facts in one pass and books them all; with the roll-up answering NaN it took that for a value, read no
 * further measure, and a query over twelve measures loaded one per pass until it gave up after ten ("Failed to load
 * all aggregations after 10 passes; there's probably a cycle").
 */
class ASlicerStandingForASetLoadsEveryMeasureInOnePassTest {

    @Test
    void twelveMeasuresOfATupleWithoutFactsAreReadInOnePass() {
        List<String> measures = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            measures.add("M" + i);
        }
        var catalog = Olap.catalog("Shop").cube("Sales", c -> {
            c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .dimension("Color", d -> d.hierarchy(h -> h.allMember("All Colors").level("Color")))
                    .dimension("Kind", d -> d.hierarchy(h -> h.allMember("All Kinds").level("Kind")));
            measures.forEach(c::measure);
        }).build();
        try (World world = World.of(catalog, store -> {
            var fact = store.fact("Sales").at("Geo", "DE").at("Color", "Red").at("Kind", "A");
            for (String measure : measures) {
                fact = fact.value(measure, 1);
            }
            fact.add();
            store.members("Geo").addPath(MemberSpec.of("IT"));
        })) {
            var run = world.run("SELECT {" + String.join(", ", measures.stream().map(m -> "[Measures].[" + m + "]")
                    .toList()) + "} ON COLUMNS, NonEmptyCrossJoin({[Geo].[Geo].[IT]}, {[Color].[Color].[Red]}) ON ROWS"
                    + " FROM [Sales] WHERE {[Kind].[Kind].[A], [Kind].[Kind].[A]}");
            assertThat(run.view()).as(run.describeFailure()).isPresent();
            assertThat(run.view().orElseThrow().axis(1).orElseThrow().size()).isZero();
        }
    }
}
