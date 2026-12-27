/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.itests.common.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.world.Await.await;
import static org.eclipse.daanse.olap.testkit.world.LoadAssert.assertThatLoading;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.time.Duration;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities;
import org.eclipse.daanse.olap.testkit.world.RunningQuery;
import org.eclipse.daanse.olap.testkit.world.SlowCellSource;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * How the engine loads cells, seen at the cell source: fetches per run, the cell cache on a second run, and a
 * query cancelled or timed out while a fetch is held back.
 *
 * <pre>
 * Amount   2023  2024  2025
 * Berlin      5    10     -
 * Jena        -    20    40
 * </pre>
 */
class LoadingTest {

    static final String YEARS = "SELECT {[Measures].[Amount]} ON 0, [Time].[Time].[Year].Members ON 1 FROM [Sales]";
    static final String YEAR_LEVEL = "[Time].[Time].[Year]";

    static World shop() {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                        .dimension("Time", d -> d.hierarchy(h -> h.level("Year")))
                        .measure("Amount"))
                .build(), store -> store
                        .fact("Sales").at("Store", "Berlin").at("Time", "2023").value("Amount", 5).add()
                        .fact("Sales").at("Store", "Berlin").at("Time", "2024").value("Amount", 10).add()
                        .fact("Sales").at("Store", "Jena").at("Time", "2024").value("Amount", 20).add()
                        .fact("Sales").at("Store", "Jena").at("Time", "2025").value("Amount", 40).add());
    }

    @Test
    void theCellsOfOneLevelComeInOneFetchAndASecondRunFromTheCellCache() {
        try (World world = shop().tracing()) {
            assertThatLoading(world, YEARS)
                    .tookFetches(1)
                    .fetchedMeasures("Amount")
                    .fetchGroupedBy(1, YEAR_LEVEL)
                    .deliveredCells(3)
                    .servedFromCacheOnSecondRun();
        }
    }

    @Test
    void aValueOfThePreviousYearKnownFromTheFormulaIsFetchedTogetherWithTheCurrentOne() {
        try (World world = shop().tracing()) {
            assertThatLoading(world, "WITH MEMBER [Measures].[Growth] AS [Measures].[Amount]"
                    + " - ([Measures].[Amount], [Time].[Time].CurrentMember.PrevMember)"
                    + " SELECT {[Measures].[Growth]} ON 0, {[Time].[Time].[2025]} ON 1 FROM [Sales]")
                    .tookFetches(1)
                    .deliveredCells(2)
                    .result().cell("2025", "Growth").hasValue(10);
        }
    }

    @Test
    void aValueOfThePreviousYearThatDependsOnTheCurrentValueTakesASecondFetch() {
        try (World world = shop().tracing()) {
            assertThatLoading(world, "WITH MEMBER [Measures].[Before] AS IIf([Measures].[Amount] > 15,"
                    + " ([Measures].[Amount], [Time].[Time].CurrentMember.PrevMember), 0)"
                    + " SELECT {[Measures].[Before]} ON 0, {[Time].[Time].[2025]} ON 1 FROM [Sales]")
                    .tookFetches(2)
                    .fetchGroupedBy(1, YEAR_LEVEL)
                    .fetchGroupedBy(2, YEAR_LEVEL)
                    .deliveredCells(2)
                    .result().cell("2025", "Before").hasValue(30);
        }
    }

    @Test
    void aShareOfTheTotalFetchesTheYearsAndTheTotalApart() {
        try (World world = shop().tracing()) {
            assertThatLoading(world, "WITH MEMBER [Measures].[Share] AS [Measures].[Amount]"
                    + " / ([Measures].[Amount], [Time].[Time].[All Time])"
                    + " SELECT {[Measures].[Share]} ON 0, [Time].[Time].[Year].Members ON 1 FROM [Sales]")
                    .tookFetches(2)
                    .fetchGroupedBy(1, YEAR_LEVEL)
                    .fetchGroupedBy(2)
                    .servedFromCacheOnSecondRun()
                    .result().cell("2025", "Share").hasNumberCloseTo(40 / 75.0, 1e-9);
        }
    }

    @Test
    void aQueryCancelledWhileAFetchIsHeldBackFailsAsCancelled() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (World world = shop().cellsThrough(slow::around).tracing()) {
            RunningQuery query = world.start(YEARS);
            await(query).untilFetchStarted();

            query.cancel();

            assertThatMdx(query.outcome()).completedWithin(Duration.ofSeconds(5)).failed().wasCancelled();
            assertThat(slow.fetchesGivenUp()).isEqualTo(1);
        } finally {
            slow.release();
        }
    }

    @Test
    void aQueryPastItsExecuteDurationWhileAFetchIsHeldBackFailsAsTimedOut() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (World world = shop().cellsThrough(slow::around).tracing().config("executeDuration", 200)) {
            QueryOutcome run = world.run(YEARS);

            assertThatMdx(run).completedWithin(Duration.ofSeconds(5)).failed().timedOut()
                    .withMessageContaining("0.2 seconds");
            assertThat(run.duration()).isGreaterThanOrEqualTo(Duration.ofMillis(200));
            assertThat(slow.fetchesGivenUp()).isEqualTo(1);
        } finally {
            slow.release();
        }
    }

    @Test
    void withoutACellCacheTheRunAfterATimeoutHasItsValues() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (World world = shop().cellsThrough(slow::around).capabilities(new ProviderCapabilities() {
            @Override
            public boolean managesOwnCellCache() {
                return true;
            }
        }).config("executeDuration", 200)) {
            assertThatMdx(world.run(YEARS)).failed().timedOut();

            slow.release();

            assertThatMdx(world.run(YEARS)).succeeded().values(5, 30, 40);
        } finally {
            slow.release();
        }
    }

    @Test
    @Disabled("Soll: the run after a timed-out run has the values 5, 30, 40. Ist: all three cells are empty -"
            + " the fetch that gave up on the timeout delivered nothing, and the cell reader put every cell it had"
            + " asked for into the cell cache of the context as known empty; without a cell cache the values come.")
    void theRunAfterATimeoutHasItsValues() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (World world = shop().cellsThrough(slow::around).config("executeDuration", 200)) {
            assertThatMdx(world.run(YEARS)).failed().timedOut();

            slow.release();

            assertThatMdx(world.run(YEARS)).succeeded().values(5, 30, 40);
        } finally {
            slow.release();
        }
    }
}
