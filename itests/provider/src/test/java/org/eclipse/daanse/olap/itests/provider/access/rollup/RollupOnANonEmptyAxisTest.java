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
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * An axis that drops its empty positions holds the same members and the same partial sums as the one that
 * keeps them.
 *
 * <pre>
 * Geo              Amount   Season
 * All Geo            35
 * └─ DE              35
 *    ├─ Berlin       10     Spring
 *    ├─ Jena         20     Spring    locked away
 *    └─ Kiel          5     Autumn
 * </pre>
 */
class RollupOnANonEmptyAxisTest {

    static final String EVERY_MEMBER = "SELECT {[Measures].[Amount]} ON 0, %s [Geo].[Geo].Members ON 1"
            + " FROM [Sales]";

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .dimension("Season", d -> d.hierarchy(h -> h.level("Season")))
                    .measure("Amount")
                    .calculatedMember("Twice", "[Measures].[Amount] * 2", m -> m
                            .hierarchy("[Measures]").formatString("#,##0.00")))
            .role("Partial", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[DE]", Access.Member.ALL)
                            .member("[Geo].[DE].[Jena]", Access.Member.NONE))))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").at("Season", "Spring").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Jena").at("Season", "Spring").value("Amount", 20).add()
                .fact("Sales").at("Geo", "DE", "Kiel").at("Season", "Autumn").value("Amount", 5).add());
    }

    @Nested
    class WhenTheAxisDropsItsEmptyPositions {

        @Test
        void theLockedMemberStaysOffTheAxisAndTheCountryShowsThePartialSum() {
            try (World world = shop()) {
                QueryOutcome run = world.run(EVERY_MEMBER.formatted("NON EMPTY"), "Partial");

                assertThatMdx(run).rows().hasNames("All Geo", "DE", "Berlin", "Kiel");
                assertThatMdx(run).values(15, 15, 10, 5);
            }
        }

        @Test
        void theAxisThatKeepsItsEmptyPositionsHoldsTheSame() {
            try (World world = shop()) {
                QueryOutcome run = world.run(EVERY_MEMBER.formatted(""), "Partial");

                assertThatMdx(run).rows().hasNames("All Geo", "DE", "Berlin", "Kiel");
                assertThatMdx(run).values(15, 15, 10, 5);
            }
        }

        @Test
         @Disabled("Expected: a crossjoin without empty combinations keeps two positions. Today: four, the positions without facts stay.")
       void aNonEmptyCrossJoinOverTheLevelKeepsTheRoleOut() {
            try (World world = shop()) {
                QueryOutcome run = world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " NON EMPTY CrossJoin([Geo].[Geo].[City].Members, [Season].[Season].Members) ON 1"
                        + " FROM [Sales]", "Partial");

                assertThatMdx(run).rows().hasSize(2);
                assertThatMdx(run).cell(on("Geo", "Berlin"), on("Season", "Spring")).hasValue(10);
                assertThatMdx(run).cell(on("Geo", "Kiel"), on("Season", "Autumn")).hasValue(5);
            }
        }

        @Test
        void aCalculatedMeasureKeepsItsFormatOnThePartialSum() {
            try (World world = shop()) {
                assertThatMdx(world.run("SELECT {[Measures].[Twice]} ON 0, NON EMPTY {[Geo].[DE]} ON 1"
                        + " FROM [Sales]", "Partial"))
                        .cell(on("Geo", "DE"), on("Measures", "Twice")).hasValue(30).isFormattedAs("30.00");
            }
        }
    }
}
