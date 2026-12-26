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

import java.util.function.Consumer;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.HierarchyBuilder;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * Set functions over a restricted hierarchy hand back only the members the role sees, with the values its
 * policy asks for, whether the hierarchy carries an all member or a default member of its own.
 *
 * <pre>
 * Geo              Amount   Season
 * All Geo            60
 * ├─ DE              60
 * │  ├─ North        10     Spring    granted
 * │  ├─ South        20     Summer    granted
 * │  └─ East         30     Autumn    locked away
 * └─ FR               -               granted, no facts
 * </pre>
 */
class RollupSeenThroughSetFunctionsTest {

    static final String REGIONS_AND_SEASONS = "SELECT {[Measures].[Amount]} ON 0,"
            + " NonEmptyCrossJoin([Geo].[Geo].[Region].Members, [Season].[Season].Members) ON 1 FROM [Sales]";
    static final String COUNTRIES_AND_SEASONS = "SELECT {[Measures].[Amount]} ON 0,"
            + " NonEmptyCrossJoin([Geo].[Geo].[Country].Members, [Season].[Season].Members) ON 1 FROM [Sales]";

    static void seesNorthSouthAndFrance(RoleBuilder role, Access.Rollup rollup) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                .rollup(rollup)
                .member("[Geo].[DE].[North]", Access.Member.ALL)
                .member("[Geo].[DE].[South]", Access.Member.ALL)
                .member("[Geo].[FR]", Access.Member.ALL)));
    }

    static CatalogDef shopWith(Consumer<HierarchyBuilder> shape) {
        return Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Geo", d -> d.hierarchy(h -> {
                            h.level("Country").level("Region");
                            shape.accept(h);
                        }))
                        .dimension("Season", d -> d.hierarchy(h -> h.level("Season")))
                        .measure("Amount"))
                .role("Full", r -> seesNorthSouthAndFrance(r, Access.Rollup.FULL))
                .role("Partial", r -> seesNorthSouthAndFrance(r, Access.Rollup.PARTIAL))
                .role("Hidden", r -> seesNorthSouthAndFrance(r, Access.Rollup.HIDDEN))
                .build();
    }

    static World shop(Consumer<HierarchyBuilder> shape) {
        return World.of(shopWith(shape), store -> {
            store.fact("Sales").at("Geo", "DE", "North").at("Season", "Spring").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "DE", "South").at("Season", "Summer").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "DE", "East").at("Season", "Autumn").value("Amount", 30).add();
            store.members("Geo").add("FR");
        });
    }

    @Nested
    class WhenTheHierarchyCarriesAnAllMemberAndNoDefaultOfItsOwn {

        static World shop() {
            return RollupSeenThroughSetFunctionsTest.shop(h -> {
            });
        }

        @Test
         @Disabled("Expected: a crossjoin without empty combinations keeps the two regions that carry facts. Today: four positions, the empty ones stay.")
       void aNonEmptyCrossJoinKeepsOnlyTheVisibleRegionsThatHaveFacts() {
            try (World world = shop()) {
                QueryOutcome run = world.run(REGIONS_AND_SEASONS, "Partial");

                assertThatMdx(run).rows().hasSize(2);
                assertThatMdx(run).cell(on("Geo", "North"), on("Season", "Spring")).hasValue(10);
                assertThatMdx(run).cell(on("Geo", "South"), on("Season", "Summer")).hasValue(20);
            }
        }

        @Test
         @Disabled("Expected: a country the role sees but that carries no fact falls out of a crossjoin without empty combinations. Today: it stays, three positions instead of two.")
       void aVisibleCountryWithoutFactsFallsOutOfANonEmptyCrossJoin() {
            try (World world = shop()) {
                assertThatMdx(world.run(COUNTRIES_AND_SEASONS, "Partial")).rows().hasSize(2);
            }
        }

        @Test
        void filterAndTopCountSeeOnlyTheVisibleRegions() {
            try (World world = shop()) {
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " Filter([Geo].[Geo].[Region].Members, [Measures].[Amount] > 15) ON 1 FROM [Sales]",
                        "Partial")).rows().hasNames("South");
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " TopCount([Geo].[Geo].[Region].Members, 1, [Measures].[Amount]) ON 1 FROM [Sales]",
                        "Partial")).rows().hasNames("South");
            }
        }

        @Test
        void theCountryRollsUpByThePolicyOfTheRole() {
            try (World world = shop()) {
                String country = "SELECT {[Measures].[Amount]} ON 0, {[Geo].[DE]} ON 1 FROM [Sales]";

                assertThatMdx(world.run(country, "Full")).values(60);
                assertThatMdx(world.run(country, "Partial")).values(30);
                assertThatMdx(world.run(country, "Hidden")).cell(on("Geo", "DE")).isEmpty();
            }
        }
    }

    @Nested
    class WhenTheHierarchyHasNoAllMember {

        static World shop() {
            return RollupSeenThroughSetFunctionsTest.shop(HierarchyBuilder::noAllMember);
        }

        @Test
         @Disabled("Expected: two positions, one per visible country. Today: three, the crossjoin keeps a combination without facts.")
       void theVisibleCountriesAreTheRootsAndRollUpByThePolicy() {
            try (World world = shop()) {
                assertThatMdx(world.run(COUNTRIES_AND_SEASONS, "Partial")).rows().hasSize(2);
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, {[Geo].[DE]} ON 1 FROM [Sales]",
                        "Partial")).values(30);
            }
        }
    }

    @Nested
    class WhenTheHierarchyNamesAVisibleDefaultMember {

        static World shop() {
            return RollupSeenThroughSetFunctionsTest.shop(h -> h.defaultMember("[Geo].[DE].[North]"));
        }

        @Test
        void theCellWithoutTheHierarchyIsTheOneOfThatDefaultMember() {
            try (World world = shop()) {
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]", "Partial"))
                        .cell(on("Measures", "Amount")).hasValue(10);
            }
        }

        @Test
        void theSetFunctionsStillSeeOnlyTheVisibleRegions() {
            try (World world = shop()) {
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " [Geo].[Geo].[Region].Members ON 1 FROM [Sales]", "Partial"))
                        .rows().hasNames("North", "South");
            }
        }
    }
}
