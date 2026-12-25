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
package org.eclipse.daanse.olap.itests.provider.core.cache;

import static org.eclipse.daanse.olap.testkit.world.LoadAssert.assertThatLoading;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.cache.CacheControl.CellRegion;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Forgetting a part of the cells asks the source again for that part, and for no more than that.
 *
 * <pre>
 * Time                     A   B   Amount
 * 2024 ├─ Q1 ├─ Jan        x   p        1
 *      │     └─ Feb        x   q        2
 *      └─ Q2 ├─ Mar        y   p        4
 *            └─ Apr        y   q        8
 * 2025 ├─ Q3 ├─ May        x   p       16
 *      │     └─ Jun        x   q       32
 *      └─ Q4 ├─ Jul        y   p       64
 *            └─ Aug        y   q      128
 * </pre>
 *
 * The amounts are powers of two, so every sum names the facts behind it exactly and a region that forgot
 * too much or too little shows in the next reading. Each case starts from a world of its own, because what
 * one forgets the next would no longer have.
 */
class FlushingAPartAsksTheSourceAgainForItTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year").level("Quarter")
                            .level("Month")))
                    .dimension("A", d -> d.hierarchy(h -> h.allMember("All A").level("Kind")))
                    .dimension("B", d -> d.hierarchy(h -> h.allMember("All B").level("Sort")))
                    .measure("Amount"))
            .build();

    private static final String ALL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";
    private static final String FIRST_YEAR = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
            + "WHERE [Time].[Time].[2024]";

    private static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Time", "2024", "Q1", "Jan").at("A", "x").at("B", "p").value("Amount", 1).add()
                .fact("Sales").at("Time", "2024", "Q1", "Feb").at("A", "x").at("B", "q").value("Amount", 2).add()
                .fact("Sales").at("Time", "2024", "Q2", "Mar").at("A", "y").at("B", "p").value("Amount", 4).add()
                .fact("Sales").at("Time", "2024", "Q2", "Apr").at("A", "y").at("B", "q").value("Amount", 8).add()
                .fact("Sales").at("Time", "2025", "Q3", "May").at("A", "x").at("B", "p").value("Amount", 16).add()
                .fact("Sales").at("Time", "2025", "Q3", "Jun").at("A", "x").at("B", "q").value("Amount", 32).add()
                .fact("Sales").at("Time", "2025", "Q4", "Jul").at("A", "y").at("B", "p").value("Amount", 64).add()
                .fact("Sales").at("Time", "2025", "Q4", "Aug").at("A", "y").at("B", "q").value("Amount", 128).add())
                .tracing();
    }

    private static CacheControl control(World world) {
        return world.connection().getCacheControl(null);
    }

    /** The region of a member and everything under it, together with the measures of the cube. */
    private static CellRegion cellsOf(World world, String mdxName) {
        CacheControl control = control(world);
        return control.createCrossjoinRegion(control.createMemberRegion(world.member(mdxName), true),
                control.createMeasuresRegion(world.cube("Sales")));
    }

    /** Forgetting one quarter: the same reading comes back, and the source is asked once more. */
    @Test
    void forgettingOneQuarterAsksAgain() {
        try (World world = shop()) {
            world.run(FIRST_YEAR);
            assertThatMdx(world.run(FIRST_YEAR)).cell(on("Measures", "Amount")).hasValue(15);

            control(world).flush(cellsOf(world, "[Time].[Time].[2024].[Q1]"));

            assertThatLoading(world, FIRST_YEAR).tookFetches(1).result()
                    .cell(on("Measures", "Amount")).hasValue(15);
        }
    }

    /** Forgetting the same quarter twice is forgetting it once: the second time has nothing left to do. */
    @Test
    void forgettingTheSameQuarterTwiceIsHarmless() {
        try (World world = shop()) {
            world.run(FIRST_YEAR);

            control(world).flush(cellsOf(world, "[Time].[Time].[2024].[Q1]"));
            control(world).flush(cellsOf(world, "[Time].[Time].[2024].[Q1]"));

            assertThatMdx(world.run(FIRST_YEAR)).cell(on("Measures", "Amount")).hasValue(15);
        }
    }

    /** Forgetting a whole year takes the quarters under it with it. */
    @Test
    void forgettingAYearTakesItsQuartersWithIt() {
        try (World world = shop()) {
            world.run(FIRST_YEAR);

            control(world).flush(cellsOf(world, "[Time].[Time].[2024]"));

            assertThatLoading(world, FIRST_YEAR).tookFetches(1).result()
                    .cell(on("Measures", "Amount")).hasValue(15);
        }
    }

    /** A range of months crossed with a member of another hierarchy forgets where the two meet. */
    @Test
    void aRangeCrossedWithAnotherHierarchyForgetsWhereTheyMeet() {
        try (World world = shop()) {
            world.run(ALL);
            CacheControl control = control(world);
            Member from = world.member("[Time].[Time].[2024].[Q1].[Jan]");
            Member to = world.member("[Time].[Time].[2024].[Q2].[Mar]");

            control.flush(control.createCrossjoinRegion(
                    control.createMemberRegion(true, from, true, to, false),
                    control.createMemberRegion(world.member("[A].[A].[x]"), true),
                    control.createMeasuresRegion(world.cube("Sales"))));

            assertThatMdx(world.run(ALL)).cell(on("Measures", "Amount")).hasValue(255);
        }
    }

    /** A range with no upper end reaches everything from its lower end on. */
    @Test
    void aRangeWithNoUpperEndReachesOnward() {
        try (World world = shop()) {
            world.run(ALL);
            CacheControl control = control(world);
            Member from = world.member("[Time].[Time].[2024].[Q1].[Feb]");

            control.flush(control.createCrossjoinRegion(
                    control.createMemberRegion(true, from, true, null, false),
                    control.createMeasuresRegion(world.cube("Sales"))));

            assertThatLoading(world, ALL).tookFetches(1).result()
                    .cell(on("Measures", "Amount")).hasValue(255);
        }
    }

    /** Forgetting the member that stands for everything, with all measures, forgets every cell. */
    @Test
    void forgettingEverythingForgetsEveryCell() {
        try (World world = shop()) {
            world.run(ALL);
            world.run(FIRST_YEAR);

            control(world).flush(cellsOf(world, "[Time].[Time].[All Time]"));

            assertThatLoading(world, ALL).tookFetches(1);
            assertThatLoading(world, FIRST_YEAR).tookFetches(1);
        }
    }

    /**
     * Where the facts change and exactly those cells are forgotten, a later reading shows the new amount --
     * also a coarser one that adds the changed part into a larger sum.
     */
    @Test
    void whatChangedIsReadAnewEvenByACoarserReading() {
        try (World world = shop()) {
            String corner = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE ([A].[A].[x], [B].[B].[q])";
            assertThatMdx(world.run(corner)).cell(on("Measures", "Amount")).hasValue(34);
            assertThatMdx(world.run(ALL)).cell(on("Measures", "Amount")).hasValue(255);

            world.store().fact("Sales").at("Time", "2024", "Q1", "Feb").at("A", "x").at("B", "q")
                    .value("Amount", 1000).add();
            CacheControl control = control(world);
            control.flush(control.createCrossjoinRegion(
                    control.createMemberRegion(world.member("[A].[A].[x]"), true),
                    control.createMemberRegion(world.member("[B].[B].[q]"), true),
                    control.createMeasuresRegion(world.cube("Sales"))));

            assertThatMdx(world.run(corner)).cell(on("Measures", "Amount")).hasValue(1034);
            assertThatMdx(world.run(ALL)).cell(on("Measures", "Amount")).hasValue(1255);
        }
    }

    /** A region that does not meet the cells read keeps them, so nothing is fetched for them again. */
    @Test
    void aRegionThatDoesNotMeetThemKeepsThem() {
        try (World world = shop()) {
            world.run(FIRST_YEAR);

            control(world).flush(cellsOf(world, "[Time].[Time].[2025]"));

            assertThatLoading(world, FIRST_YEAR).fetchedNothing();
        }
    }

    /**
     * After forgetting one finer cell, a coarser query over it shows the new value exactly in the target cell the
     * forgotten cell goes into; the other target cells are what they were. A fact added to Jan after the first
     * reading reaches Q1 and 2024 but not Q2 (on the provider's side).
     */
    @Test
    void aCoarserQueryShowsTheNewValueOnlyWhereTheForgottenCellGoes() {
        try (World world = shop()) {
            String quarters = "SELECT {[Measures].[Amount]} ON 0, [Time].[Time].[Quarter].Members ON 1 FROM [Sales]";
            world.run("SELECT {[Measures].[Amount]} ON 0, [Time].[Time].[Month].Members ON 1 FROM [Sales]");
            world.run(quarters);
            world.store().fact("Sales").at("Time", "2024", "Q1", "Jan").at("A", "x").at("B", "p").value("Amount", 1000).add();

            control(world).flush(cellsOf(world, "[Time].[Time].[2024].[Q1].[Jan]"));

            var result = world.run(quarters);
            assertThatMdx(result).cell(on("Time", "Q1"), on("Measures", "Amount")).hasValue(1003);
            assertThatMdx(result).cell(on("Time", "Q2"), on("Measures", "Amount")).hasValue(12);
            assertThatMdx(result).cell(on("Time", "Q3"), on("Measures", "Amount")).hasValue(48);
        }
    }
}
