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

import java.util.function.Consumer;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.store.MemoryStore;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * A restricted hierarchy nobody names on an axis still restricts, because its default member aggregates the
 * roots the role may see by the policy of the role.
 *
 * <pre>
 * Geo              Amount        Channel        Amount
 * All Geo            140         All Channel      140
 * ├─ DE               60         ├─ Web            70
 * │  ├─ Berlin        20         └─ Kiosk          70
 * │  └─ Jena          40
 * └─ FR               80
 *    └─ Paris         80
 *
 * Every city has the same amount under each channel: Berlin 10, Jena 20, Paris 40.
 * </pre>
 */
class RollupOfAHierarchyOffTheAxisTest {

    static final String EVERY_CHANNEL =
            "SELECT {[Measures].[Amount]} ON 0, [Channel].[Channel].Members ON 1 FROM [Sales]";

    static CatalogDef cities(Access.Rollup rollup, String locked) {
        return cities(rollup, locked, granted -> {
        });
    }

    /**
     * @param rollup how the role adds up what it may see
     * @param locked a member to lock away, or null for none
     * @param granted what else the role names on the geography, for a role that names its members
     */
    static CatalogDef cities(Access.Rollup rollup, String locked,
            Consumer<RoleBuilder
                    .HierarchyGrantBuilder> granted) {
        return Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                        .dimension("Channel", d -> d.hierarchy(h -> h.level("Channel")))
                        .measure("Amount"))
                .role("Cities", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                        .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> {
                            h.topLevel("[Geo].[City]").rollup(rollup);
                            if (locked != null) {
                                h.member(locked, Access.Member.NONE);
                            }
                            granted.accept(h);
                        })))
                .role("CitiesOnly", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                        .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                                .topLevel("[Geo].[City]").bottomLevel("[Geo].[City]").rollup(rollup))))
                .role("CitiesAgain", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                        .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                                .topLevel("[Geo].[City]").bottomLevel("[Geo].[City]").rollup(rollup))))
                .unionRole("EitherWay", "CitiesOnly", "CitiesAgain")
                .build();
    }

    static final Consumer<MemoryStore> FILLING =
            store -> store
                    .fact("Sales").at("Geo", "DE", "Berlin").at("Channel", "Web").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "DE", "Berlin").at("Channel", "Kiosk").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "DE", "Jena").at("Channel", "Web").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "DE", "Jena").at("Channel", "Kiosk").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "FR", "Paris").at("Channel", "Web").value("Amount", 40).add()
                    .fact("Sales").at("Geo", "FR", "Paris").at("Channel", "Kiosk").value("Amount", 40).add();

    static World shop(Access.Rollup rollup, String locked) {
        return World.of(cities(rollup, locked), FILLING);
    }

    /**
     * Where a query stands when it names nothing of a hierarchy the role sees only in part: above several
     * visible roots, at a stand-in carrying their aggregate as the rollup says -- FULL and PARTIAL the sum of
     * what the role sees, HIDDEN nothing. The aggregate over the visible roots is the rule, and both arts
     * stand there.
     */
    @Nested
    class WhenTheRoleLeavesSeveralRootsVisible {

        @Test
        void rollingUpInFullTheStandInCarriesTheAggregateOfEveryVisibleRoot() {
            try (World world = shop(Access.Rollup.FULL, null)) {
                // every city the role sees, as naming them all in the slicer shows
                assertThatMdx(world.run(EVERY_CHANNEL, "Cities")).values(140, 70, 70);
            }
        }

        /**
         * The stand-in shows the first root the role sees -- its name and its level --, as Mondrian wraps it,
         * and it carries the aggregate of every visible root.
         */
        @Test
        void theStandInShowsTheFirstVisibleRootAndCarriesTheAggregate() {
            try (World world = shop(Access.Rollup.FULL, null)) {
                var outcome = world.run("SELECT {[Geo].[Geo].DefaultMember} ON 0 FROM [Sales]", "Cities");
                assertThatMdx(outcome).columns().hasUniqueNames("[Geo].[Geo].[DE].[Berlin]");
                assertThatMdx(outcome).values(140);
            }
        }

        @Test
        void rollingUpInPartTheStandInCarriesTheAggregateOfEveryVisibleRoot() {
            try (World world = shop(Access.Rollup.PARTIAL, null)) {
                assertThatMdx(world.run(EVERY_CHANNEL, "Cities")).values(140, 70, 70);
            }
        }

        @Test
        void namingEveryVisibleRootInTheSlicerShowsTheWholeAmount() {
            // the query names the roots itself, so no default member and no rollup is involved
            try (World world = shop(Access.Rollup.FULL, null)) {
                assertThatMdx(world.run(EVERY_CHANNEL + " WHERE {[Geo].[DE].[Berlin], [Geo].[DE].[Jena],"
                        + " [Geo].[FR].[Paris]}", "Cities")).values(140, 70, 70);
            }
        }

        @Test
        void rollingUpInPartNamingNothingShowsTheSameAsNamingEveryVisibleRoot() {
            try (World world = shop(Access.Rollup.PARTIAL, null)) {
                assertThatMdx(world.run(EVERY_CHANNEL, "Cities")).values(140, 70, 70);
                assertThatMdx(world.run(EVERY_CHANNEL + " WHERE {[Geo].[DE].[Berlin], [Geo].[DE].[Jena],"
                        + " [Geo].[FR].[Paris]}", "Cities")).values(140, 70, 70);
            }
        }

        @Test
        void aUnionOfTwoRolesBoundToTheSameLevelAggregatesTheSameWay() {
            try (World world = shop(Access.Rollup.PARTIAL, null)) {
                assertThatMdx(world.run(EVERY_CHANNEL, "EitherWay")).values(140, 70, 70);
            }
        }
    }

    /**
     * A list of members a role names is read as "these and no others": naming one member -- even to lock it
     * away -- denies everything unnamed at that level. A role that wants to lock one city away and keep the
     * others therefore names the others too.
     */
    @Nested
    class WhenOneOfTheVisibleRootsIsLockedAway {

        @Test
        void namingTheCitiesThatStayLeavesTheLockedOneOutOfTheAggregate() {
            try (World world = World.of(cities(Access.Rollup.PARTIAL, null, keep -> keep
                    .member("[Geo].[DE].[Berlin]", Access.Member.ALL)
                    .member("[Geo].[FR].[Paris]", Access.Member.ALL)
                    .member("[Geo].[DE].[Jena]", Access.Member.NONE)), FILLING)) {
                // Berlin 20 and Paris 80 of the 140, so fifty a channel
                assertThatMdx(world.run(EVERY_CHANNEL, "Cities")).values(100, 50, 50);
            }
        }

        @Test
        void lockingOneAwayWithoutNamingTheOthersLeavesNothingVisible() {
            try (World world = shop(Access.Rollup.PARTIAL, "[Geo].[DE].[Jena]")) {
                // the one name turns the rest off: there is nothing left to stand at
                assertThatMdx(world.run(EVERY_CHANNEL, "Cities")).values(null, null, null);
            }
        }
    }
}
