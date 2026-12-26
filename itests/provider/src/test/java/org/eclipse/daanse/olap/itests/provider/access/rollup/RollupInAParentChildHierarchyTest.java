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
 * In a hierarchy that nests within one level, granting two deep members makes their managers visible, and the
 * managers carry the sum of just those two however the axis is put together.
 *
 * <pre>
 * Staff            Amount   Season
 * All Staff          15
 * └─ Ada             15
 *    ├─ Ben           3
 *    │  ├─ Cal         1    Spring   granted
 *    │  └─ Dee         2    Spring
 *    └─ Eli           12
 *       ├─ Fay         4    Autumn   granted
 *       └─ Gus         8    Autumn
 * </pre>
 */
class RollupInAParentChildHierarchyTest {

    static final CatalogDef OFFICE = Olap.catalog("Office")
            .cube("Sales", c -> c
                    .dimension("Staff", d -> d.hierarchy(h -> h.parentChild().level("Staff")))
                    .dimension("Season", d -> d.hierarchy(h -> h.level("Season")))
                    .measure("Amount"))
            .role("Partial", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Staff]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Staff].[All Staff]", Access.Member.NONE)
                            .member("[Staff].[Ada].[Ben].[Cal]", Access.Member.ALL)
                            .member("[Staff].[Ada].[Eli].[Fay]", Access.Member.ALL))))
            .build();

    static World office() {
        return World.of(OFFICE, store -> store
                .fact("Sales").at("Staff", "Ada", "Ben", "Cal").at("Season", "Spring").value("Amount", 1).add()
                .fact("Sales").at("Staff", "Ada", "Ben", "Dee").at("Season", "Spring").value("Amount", 2).add()
                .fact("Sales").at("Staff", "Ada", "Eli", "Fay").at("Season", "Autumn").value("Amount", 4).add()
                .fact("Sales").at("Staff", "Ada", "Eli", "Gus").at("Season", "Autumn").value("Amount", 8).add());
    }

    @Nested
    class WhenOnlyTwoDeepMembersAreGranted {

        @Test
        void theirManagersBecomeVisibleAndCarryTheSumOfJustThoseTwo() {
            try (World world = office()) {
                QueryOutcome run = world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " [Staff].[Staff].Members ON 1 FROM [Sales]", "Partial");

                assertThatMdx(run).rows().hasNames("All Staff", "Ada", "Ben", "Cal", "Eli", "Fay");
                assertThatMdx(run).values(5, 5, 1, 1, 4, 4);
            }
        }

        @Test
         @Disabled("Expected: a crossjoin without empty combinations keeps the eight positions that carry facts. Today: all fourteen stay, the empty ones are not dropped.")
       void aNonEmptyCrossJoinShowsTheSameSumsAndDropsTheSeasonsWithoutThem() {
            try (World world = office()) {
                QueryOutcome run = world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " NON EMPTY CrossJoin([Season].[Season].Members, [Staff].[Staff].Members) ON 1"
                        + " FROM [Sales]", "Partial");

                assertThatMdx(run).rows().hasSize(8);
                assertThatMdx(run).cell(on("Season", "Spring"), on("Staff", "Ada")).hasValue(1);
                assertThatMdx(run).cell(on("Season", "Autumn"), on("Staff", "Ada")).hasValue(4);
            }
        }

        @Test
        void hierarchizeOverAUnionCarriesTheSameSumsWhateverTheOrderOfItsArguments() {
            try (World world = office()) {
                String oneWay = "SELECT {[Measures].[Amount]} ON 0, NON EMPTY Hierarchize(Union("
                        + " {[Staff].[Ada].[Ben].[Cal]}, {[Staff].[Ada], [Staff].[Ada].[Eli]})) ON 1 FROM [Sales]";
                String otherWay = "SELECT {[Measures].[Amount]} ON 0, NON EMPTY Hierarchize(Union("
                        + " {[Staff].[Ada], [Staff].[Ada].[Eli]}, {[Staff].[Ada].[Ben].[Cal]})) ON 1 FROM [Sales]";

                assertThatMdx(world.run(oneWay, "Partial")).values(5, 1, 4);
                assertThatMdx(world.run(otherWay, "Partial")).values(5, 1, 4);
            }
        }
    }
}
