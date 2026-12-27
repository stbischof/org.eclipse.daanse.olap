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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.provider.metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A level whose members carry an order key of their own: every way of listing them follows that key within
 * each parent and the key of the member at a tie, whatever was loaded before and in whichever cube.
 * The parents are p1 (key 2) and p2 (key 1); under p1 c1 (3), c2 (1), c3 (1), under p2 d1 (2), d2 (1).
 */
class MembersInTheirOrderKeyOrderTest {

    static CatalogDef catalog() {
        return Olap.catalog("Shop")
                .dimension("P", d -> d.hierarchy(h -> h.level("P", l -> l.ordered()).level("C", l -> l.ordered())))
                .cube("Sales", c -> c.dimension("P").dimension("B", d -> d.hierarchy(h -> h.level("B")))
                        .measure("Amount"))
                .cube("Returns", c -> c.dimension("P").measure("Given"))
                .virtualCube("Both", v -> v.cube("Sales").cube("Returns")
                        .measure("Sales", "Amount").measure("Returns", "Given"))
                .build();
    }

    static World shop() {
        return World.of(catalog(), store -> {
            store.members("P")
                    .addPath(MemberSpec.of("p1").orderKey(2), MemberSpec.of("c1").orderKey(3))
                    .addPath(MemberSpec.of("p1").orderKey(2), MemberSpec.of("c2").orderKey(1))
                    .addPath(MemberSpec.of("p1").orderKey(2), MemberSpec.of("c3").orderKey(1))
                    .addPath(MemberSpec.of("p2").orderKey(1), MemberSpec.of("d1").orderKey(2))
                    .addPath(MemberSpec.of("p2").orderKey(1), MemberSpec.of("d2").orderKey(1));
            // sparse facts: only c1 and d2 sell, all of them return
            store.fact("Sales").at("P", "p1", "c1").at("B", "x").value("Amount", 1).add()
                    .fact("Sales").at("P", "p2", "d2").at("B", "y").value("Amount", 2).add();
            for (String[] path : new String[][] { { "p1", "c1" }, { "p1", "c2" }, { "p1", "c3" }, { "p2", "d1" },
                    { "p2", "d2" } }) {
                store.fact("Returns").at("P", (Object[]) path).value("Given", 1).add();
            }
        }).config("compareSiblingsByOrderKey", true);
    }

    private static void hasRows(World world, String cube, String set, String... names) {
        assertThatMdx(world.run("SELECT {[Measures].DefaultMember} ON 0, " + set + " ON 1 FROM [" + cube + "]"))
                .succeeded().rows().hasNames(names);
    }

    @Test
    void everyListingFollowsTheKeyWithinItsParentAndTheMemberKeyAtATie() {
        try (World world = shop()) {
            hasRows(world, "Sales", "[P].[P].[P].Members", "p2", "p1");
            hasRows(world, "Sales", "[P].[P].[p1].Children", "c2", "c3", "c1");
            hasRows(world, "Sales", "[P].[P].[C].Members", "d2", "d1", "c2", "c3", "c1");
            hasRows(world, "Sales", "[P].[P].[C].AllMembers", "d2", "d1", "c2", "c3", "c1");
            hasRows(world, "Sales", "Hierarchize({[P].[P].[p1].[c1], [P].[P].[p2].[d1], [P].[P].[p1], [P].[P].[p2]})",
                    "p2", "d1", "p1", "c1");
            hasRows(world, "Both", "[P].[P].[C].Members", "d2", "d1", "c2", "c3", "c1");
        }
    }

    @Test
    void whatAnEarlierQueryLoadedLeavesTheOrderAsItIs() {
        try (World world = shop()) {
            world.run("SELECT NonEmptyCrossJoin(Except([P].[P].[C].Members, {[P].[P].[p2].[d1]}), [B].[B].[B].Members)"
                    + " ON 0 FROM [Sales]");

            hasRows(world, "Sales", "[P].[P].[C].Members", "d2", "d1", "c2", "c3", "c1");
            hasRows(world, "Sales", "Tail([P].[P].[C].Members, 1)", "c1");
        }
    }

    @Test
    void twoCubesOverTheSharedDimensionKeepTheirOrdinalsApart() {
        try (World world = shop()) {
            hasRows(world, "Sales", "[P].[P].[C].Members", "d2", "d1", "c2", "c3", "c1");
            hasRows(world, "Returns", "[P].[P].[C].Members", "d2", "d1", "c2", "c3", "c1");
            hasRows(world, "Sales", "[P].[P].[C].Members", "d2", "d1", "c2", "c3", "c1");
            Member c1 = world.member("Sales", "[P].[P].[p1].[c1]");
            Member d2 = world.member("Sales", "[P].[P].[p2].[d2]");
            assertThat(d2.getOrdinal()).isLessThan(c1.getOrdinal());
        }
    }

    /**
     * The first load of both cubes at the same time on a cold world, twenty times over: whichever cube loads the
     * shared dimension first, both list it in order-key order and the ordinals follow it.
     */
    @Test
    void loadingTwoCubesAtOnceOnAColdWorldKeepsTheOrderInBoth() throws Exception {
        for (int round = 0; round < 20; round++) {
            try (World world = shop()) {
                CountDownLatch start = new CountDownLatch(1);
                ExecutorService pool = Executors.newFixedThreadPool(2);
                try {
                    List<Future<List<String>>> lists = new ArrayList<>();
                    for (String cube : List.of("Sales", "Returns")) {
                        lists.add(pool.submit(() -> {
                            start.await();
                            var outcome = world.run("SELECT {[Measures].DefaultMember} ON 0, [P].[P].[C].Members ON 1 FROM [" + cube + "]");
                            return outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure()))
                                    .axis(1).orElseThrow().names();
                        }));
                    }
                    start.countDown();
                    for (var list : lists) {
                        assertThat(list.get(30, TimeUnit.SECONDS)).as("round " + round)
                                .containsExactly("d2", "d1", "c2", "c3", "c1");
                    }
                } finally {
                    pool.shutdownNow();
                }
                Member c1 = world.member("Sales", "[P].[P].[p1].[c1]");
                Member d2 = world.member("Sales", "[P].[P].[p2].[d2]");
                assertThat(d2.getOrdinal()).as("round " + round).isLessThan(c1.getOrdinal());
                Member c1r = world.member("Returns", "[P].[P].[p1].[c1]");
                Member d2r = world.member("Returns", "[P].[P].[p2].[d2]");
                assertThat(d2r.getOrdinal()).as("round " + round).isLessThan(c1r.getOrdinal());
            }
        }
    }
}
