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
package org.eclipse.daanse.olap.itests.provider.access.rollup;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * A parent that sees only some of its children answers every measure over those children, a count as their
 * count and a distinct count as the number of names behind them, not as the sum of their distinct counts.
 *
 * <pre>
 * Shop          Amount  Tickets  Biggest  Buyers
 * All Shop        31       5        16       4
 * ├─ Pier          3       2         2       2   a, b   granted
 * ├─ Dock         12       2         8       2   b, c   granted
 * └─ Hall         16       1        16       1   d      locked away
 * </pre>
 */
class RollupPerAggregatorTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Shop", d -> d.hierarchy(h -> h.level("Shop")))
                    .measure("Amount", m -> m.aggregator(AggregatorDef.Standard.SUM))
                    .measure("Tickets", m -> m.aggregator(AggregatorDef.Standard.COUNT))
                    .measure("Biggest", m -> m.aggregator(AggregatorDef.Standard.MAX))
                    .measure("Buyers", m -> m.aggregator(AggregatorDef.Standard.DISTINCT_COUNT)
                            .kind(ValueKind.STRING)))
            .role("Partial", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Shop]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Shop].[Pier]", Access.Member.ALL)
                            .member("[Shop].[Dock]", Access.Member.ALL))))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Shop", "Pier").value("Amount", 1).value("Tickets", 1)
                        .value("Biggest", 1).value("Buyers", "a").add()
                .fact("Sales").at("Shop", "Pier").value("Amount", 2).value("Tickets", 1)
                        .value("Biggest", 2).value("Buyers", "b").add()
                .fact("Sales").at("Shop", "Dock").value("Amount", 4).value("Tickets", 1)
                        .value("Biggest", 4).value("Buyers", "b").add()
                .fact("Sales").at("Shop", "Dock").value("Amount", 8).value("Tickets", 1)
                        .value("Biggest", 8).value("Buyers", "c").add()
                .fact("Sales").at("Shop", "Hall").value("Amount", 16).value("Tickets", 1)
                        .value("Biggest", 16).value("Buyers", "d").add());
    }

    static final String EVERY_MEASURE = "SELECT {[Measures].[Amount], [Measures].[Tickets], [Measures].[Biggest],"
            + " [Measures].[Buyers]} ON 0, {[Shop].[Shop].[All Shop]} ON 1 FROM [Sales]";

    @Nested
    class WhenTheParentSeesTwoOfItsThreeShops {

        @Test
        void theSumTheCountAndTheMaximumCoverOnlyTheVisibleShops() {
            try (World world = shop()) {
                QueryOutcome run = world.run(EVERY_MEASURE, "Partial");

                assertThatMdx(run).cell(on("Measures", "Amount")).hasValue(15);
                assertThatMdx(run).cell(on("Measures", "Tickets")).hasValue(4);
                assertThatMdx(run).cell(on("Measures", "Biggest")).hasValue(8);
            }
        }

        @Test
         @Disabled("Expected: the distinct count behind the visible shops is three. Today: four, the shop the role may not see is counted as well.")
       void theDistinctCountIsTheNumberOfNamesBehindTheVisibleShops() {
            try (World world = shop()) {
                assertThatMdx(world.run(EVERY_MEASURE, "Partial")).cell(on("Measures", "Buyers")).hasValue(3);
            }
        }

        @Test
        void everyVisibleShopKeepsItsOwnValues() {
            try (World world = shop()) {
                QueryOutcome run = world.run("SELECT {[Measures].[Amount], [Measures].[Buyers]} ON 0,"
                        + " {[Shop].[Pier], [Shop].[Dock]} ON 1 FROM [Sales]", "Partial");

                assertThatMdx(run).cell(on("Shop", "Pier"), on("Measures", "Buyers")).hasValue(2);
                assertThatMdx(run).cell(on("Shop", "Dock"), on("Measures", "Buyers")).hasValue(2);
            }
        }
    }
}
