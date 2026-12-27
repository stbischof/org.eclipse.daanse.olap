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
package org.eclipse.daanse.olap.itests.provider.measure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.junit.jupiter.api.Test;

/**
 * A group that reaches a dimension above its key says nothing for a cell on a level finer than its
 * granularity (Analysis Services shows the months under the quarters of a quota planned by quarter empty),
 * while its quarters and years answer; a group that reaches every level answers on the months.
 */
class AGroupSaysNothingBelowItsGranularityTest {

    private static World planned() {
        return World.of(Olap.catalog("Plan")
                .cube("Plan", c -> c
                        .dimension("Period", d -> d.hierarchy(h -> h.allMember("All Periods").level("Year")
                                .level("Quarter").level("Month")))
                        .measureGroup("Sales", g -> g.dimension("Period").factSet("sales"))
                        .measure("Sales", "Amount", m -> {
                        })
                        .measureGroup("Quota", g -> g.dimension("Period", "Quarter", List.of("Period.Month"))
                                .factSet("quota"))
                        .measure("Quota", "Target", m -> {
                        }))
                .build(), store -> {
                    store.fact("sales").at("Period", "2013", "Q1", "M1").value("Amount", 10).add();
                    store.fact("sales").at("Period", "2013", "Q1", "M2").value("Amount", 20).add();
                    store.fact("quota").at("Period", "2013", "Q1", "M1").value("Target", 100).add();
                });
    }

    private static Object cell(World world, String measure, String period) {
        return world.run("SELECT {[Measures].[" + measure + "]} ON 0 FROM [Plan] WHERE [Period].[Period]." + period)
                .view().orElseThrow().cell(Coord.of(0)).orElseThrow().value();
    }

    @Test
    void aMonthSaysNothingForTheQuota() {
        try (World world = planned()) {
            assertThat(cell(world, "Target", "[2013].[Q1].[M1]")).isNull();
            assertThat(((Number) cell(world, "Amount", "[2013].[Q1].[M1]")).doubleValue()).isCloseTo(10, within(1e-9));
        }
    }

    @Test
    void theQuartersAndYearsAnswer() {
        try (World world = planned()) {
            assertThat(((Number) cell(world, "Target", "[2013].[Q1]")).doubleValue()).isCloseTo(100, within(1e-9));
            assertThat(((Number) cell(world, "Target", "[2013]")).doubleValue()).isCloseTo(100, within(1e-9));
        }
    }
}
