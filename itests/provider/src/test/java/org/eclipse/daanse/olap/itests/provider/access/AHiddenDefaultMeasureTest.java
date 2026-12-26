/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.provider.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A role that hides the default measure stands at the first measure it sees, as Mondrian does: the measures have no
 * All member, but a stand-in aggregate of several measures (the answer for a dimension) is no measure, and a query
 * with a set in the slicer would fail casting it to one.
 *
 * <pre>
 * Kind   A   B   C        role "Dev" sees B and C
 * x      1   2   4
 * y      8  16  32
 * </pre>
 */
class AHiddenDefaultMeasureTest {

    private static World shop() {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Kind", d -> d.hierarchy(h -> h.allMember("All Kinds").level("Kind")))
                        .dimension("Shop", d -> d.hierarchy(h -> h.allMember("All Shops").level("Shop")))
                        .measure("A").measure("B").measure("C"))
                .role("Dev", r -> r.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Measures]",
                        Access.Hierarchy.CUSTOM, h -> h
                                .member("[Measures].[B]", Access.Member.ALL)
                                .member("[Measures].[C]", Access.Member.ALL))))
                .build(), store -> store
                        .fact("Sales").at("Kind", "x").at("Shop", "s1").value("A", 1).value("B", 2).value("C", 4).add()
                        .fact("Sales").at("Kind", "y").at("Shop", "s2").value("A", 8).value("B", 16).value("C", 32).add());
    }

    @Test
    void theRoleStandsAtTheFirstMeasureItSees() {
        try (World world = shop()) {
            var measures = world.cube("Sales").getHierarchies().stream()
                    .filter(h -> h.getDimension().isMeasures()).findFirst().orElseThrow();
            var standing = world.reader("Dev").getHierarchyDefaultMember(measures);
            assertThat(standing).isInstanceOf(Measure.class);
            assertThat(standing.getName()).isEqualTo("B");
        }
    }

    @Test
    void aSetInTheSlicerIsReadAtThatMeasure() {
        try (World world = shop()) {
            assertThatMdx(world.run("SELECT {[Kind].[Kind].[All Kinds]} ON 0 FROM [Sales]"
                    + " WHERE {[Shop].[Shop].[s1], [Shop].[Shop].[s2]}", "Dev")).values(18);
        }
    }
}
