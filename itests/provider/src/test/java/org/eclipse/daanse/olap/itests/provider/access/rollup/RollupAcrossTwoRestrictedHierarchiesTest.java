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

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * When a role restricts two hierarchies at once, a tuple of restricted members counts only the facts that are
 * visible in both of them.
 *
 * <pre>
 * Area                  Line                 Every town sells every item once, so
 * All Area   16         All Line  16         a tuple counts towns times items.
 * ├─ North    8         ├─ Tools   8
 * │  ├─ Ashby 4    locked  │  ├─ Hammer 4  locked
 * │  └─ Barrow 4        │  └─ Saw     4
 * └─ South    8         └─ Toys      8
 *    ├─ Crewe 4            ├─ Kite    4
 *    └─ Deal  4            └─ Ball    4
 * </pre>
 */
class RollupAcrossTwoRestrictedHierarchiesTest {

    static final List<List<String>> TOWNS = List.of(List.of("North", "Ashby"), List.of("North", "Barrow"),
            List.of("South", "Crewe"), List.of("South", "Deal"));
    static final List<List<String>> ITEMS = List.of(List.of("Tools", "Hammer"), List.of("Tools", "Saw"),
            List.of("Toys", "Kite"), List.of("Toys", "Ball"));

    static final String FOUR_TUPLES = "SELECT {[Measures].[Amount]} ON 0,"
            + " {([Area].[North], [Line].[Tools]), ([Area].[South], [Line].[Tools]),"
            + " ([Area].[North], [Line].[Toys]), ([Area].[South], [Line].[Toys])} ON 1 FROM [Sales]";

    static void seesEverythingButAshbyAndHammer(RoleBuilder role, Access.Rollup rollup) {
        role.cube("Sales", Access.Cube.ALL, c -> c
                .hierarchy("[Area]", Access.Hierarchy.CUSTOM, h -> h
                        .rollup(rollup)
                        .member("[Area].[North]", Access.Member.ALL)
                        .member("[Area].[South]", Access.Member.ALL)
                        .member("[Area].[North].[Ashby]", Access.Member.NONE))
                .hierarchy("[Line]", Access.Hierarchy.CUSTOM, h -> h
                        .rollup(rollup)
                        .member("[Line].[Tools]", Access.Member.ALL)
                        .member("[Line].[Toys]", Access.Member.ALL)
                        .member("[Line].[Tools].[Hammer]", Access.Member.NONE)));
    }

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Area", d -> d.hierarchy(h -> h.level("Region").level("Town")))
                    .dimension("Line", d -> d.hierarchy(h -> h.level("Family").level("Item")))
                    .dimension("Season", d -> d.hierarchy(h -> h.level("Season")))
                    .measure("Amount"))
            .role("Full", r -> seesEverythingButAshbyAndHammer(r, Access.Rollup.FULL))
            .role("Partial", r -> seesEverythingButAshbyAndHammer(r, Access.Rollup.PARTIAL))
            .role("Hidden", r -> seesEverythingButAshbyAndHammer(r, Access.Rollup.HIDDEN))
            .build();

    static World shop() {
        return World.of(SHOP, store -> {
            for (List<String> town : TOWNS) {
                for (List<String> item : ITEMS) {
                    store.fact("Sales").at("Area", town.get(0), town.get(1))
                            .at("Line", item.get(0), item.get(1)).at("Season", "Spring")
                            .value("Amount", 1).add();
                }
            }
            store.members("Season").add("Autumn");
        });
    }

    @Nested
    class WhenBothHierarchiesLockOneOfTheirLeaves {

        @Test
        void fullKeepsTheWholeValueOfEveryTuple() {
            try (World world = shop()) {
                QueryOutcome run = world.run(FOUR_TUPLES, "Full");

                assertThatMdx(run).cell(on("Area", "North"), on("Line", "Tools")).hasValue(4);
                assertThatMdx(run).cell(on("Area", "South"), on("Line", "Tools")).hasValue(4);
                assertThatMdx(run).cell(on("Area", "North"), on("Line", "Toys")).hasValue(4);
                assertThatMdx(run).cell(on("Area", "South"), on("Line", "Toys")).hasValue(4);
            }
        }

        @Test
        void partialCountsOnlyTheFactsVisibleInBothHierarchies() {
            try (World world = shop()) {
                QueryOutcome run = world.run(FOUR_TUPLES, "Partial");

                assertThatMdx(run).cell(on("Area", "North"), on("Line", "Tools")).hasValue(1);
                assertThatMdx(run).cell(on("Area", "South"), on("Line", "Tools")).hasValue(2);
                assertThatMdx(run).cell(on("Area", "North"), on("Line", "Toys")).hasValue(2);
                assertThatMdx(run).cell(on("Area", "South"), on("Line", "Toys")).hasValue(4);
            }
        }

        @Test
        void hiddenEmptiesEveryTupleWhoseMembersHaveLockedDescendants() {
            try (World world = shop()) {
                QueryOutcome run = world.run(FOUR_TUPLES, "Hidden");

                assertThatMdx(run).cell(on("Area", "North"), on("Line", "Tools")).isEmpty();
                assertThatMdx(run).cell(on("Area", "South"), on("Line", "Tools")).isEmpty();
                assertThatMdx(run).cell(on("Area", "North"), on("Line", "Toys")).isEmpty();
                assertThatMdx(run).cell(on("Area", "South"), on("Line", "Toys")).hasValue(4);
            }
        }

        @Test
        void theDefaultMembersOfBothHierarchiesRollUpByThePolicy() {
            try (World world = shop()) {
                String everything = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";

                assertThatMdx(world.run(everything, "Full")).cell(on("Measures", "Amount")).hasValue(16);
                assertThatMdx(world.run(everything, "Partial")).cell(on("Measures", "Amount")).hasValue(9);
                assertThatMdx(world.run(everything, "Hidden")).cell(on("Measures", "Amount")).isEmpty();
            }
        }
    }

    @Nested
    class WhenTheQueryCrossesTheVisibleChildrenItself {

        @Test
        void theCrossJoinHoldsOneTupleWithTheSamePartialSum() {
            try (World world = shop()) {
                QueryOutcome run = world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " CrossJoin([Area].[North].Children, [Line].[Tools].Children) ON 1 FROM [Sales]",
                        "Partial");

                assertThatMdx(run).rows().hasSize(1);
                assertThatMdx(run).cell(on("Area", "Barrow"), on("Line", "Saw")).hasValue(1);
            }
        }

        @Test
        void anAggregateOverACrossJoinWithAThirdHierarchyCarriesThePartialSum() {
            try (World world = shop()) {
                String mdx = "WITH MEMBER [Measures].[Across] AS"
                        + " Aggregate(CrossJoin({[Season].[Spring], [Season].[Autumn]}, {[Area].[North]}),"
                        + " [Measures].[Amount])"
                        + " SELECT {[Measures].[Across]} ON 0 FROM [Sales]";

                assertThatMdx(world.run(mdx, "Full")).cell(on("Measures", "Across")).hasValue(8);
                assertThatMdx(world.run(mdx, "Partial")).cell(on("Measures", "Across")).hasValue(3);
                assertThatMdx(world.run(mdx, "Hidden")).cell(on("Measures", "Across")).isEmpty();
            }
        }
    }
}
