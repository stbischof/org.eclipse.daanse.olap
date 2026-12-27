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
package org.eclipse.daanse.olap.itests.common.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.world.EventAssert.assertThatEvents;
import static org.eclipse.daanse.olap.testkit.world.EventAssert.assertThatEventsOf;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.monitor.event.ConnectionEndEvent;
import org.eclipse.daanse.olap.api.monitor.event.ConnectionStartEvent;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionEndEvent;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionPhaseEvent;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionStartEvent;
import org.eclipse.daanse.olap.api.monitor.event.MdxStatementEndEvent;
import org.eclipse.daanse.olap.api.monitor.event.MdxStatementStartEvent;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.Await;
import org.eclipse.daanse.olap.testkit.world.EventTrace;
import org.eclipse.daanse.olap.testkit.world.RunningQuery;
import org.eclipse.daanse.olap.testkit.world.SlowCellSource;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * What a context announces while a query runs: the connection that opens, the query that starts and ends with
 * its counters, the statement that closes.
 *
 * <pre>
 * Store        Amount
 * DE / Berlin     10
 * DE / Jena       20
 * FR / Paris      40
 * </pre>
 */
class QueryEventsTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";
    private static final String CITIES =
            "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";
    private static final String NOWHERE = "SELECT {[Measures].[Nowhere]} ON 0 FROM [Sales]";

    private static World shop() {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                        .measure("Amount"))
                .build(), store -> store
                        .fact("Sales").at("Store", "DE", "Berlin").value("Amount", 10).add()
                        .fact("Sales").at("Store", "DE", "Jena").value("Amount", 20).add()
                        .fact("Sales").at("Store", "FR", "Paris").value("Amount", 40).add())
                .recordingEvents();
    }

    @Nested
    class WhenAQueryRunsToItsEnd {

        /** A query whose budget is spent ends once, as a timeout. */
        @Test
        void aSpentBudgetEndsTheQueryOnceAsATimeout() {
            try (World world = shop().config("executeDuration", 1).config("executeDurationUnit", "NANOSECONDS")) {
                assertThatEventsOf(world, CITIES).endedTheQueryAs(Execution.State.TIMEOUT).sent(ExecutionEndEvent.class, 1);
            }
        }

        @Test
        void theConnectionTheQueryAndTheStatementAreAnnouncedInThatOrder() {
            try (World world = shop()) {
                assertThatEventsOf(world, CITIES).sentInOrder(ConnectionStartEvent.class, MdxStatementStartEvent.class,
                        ExecutionStartEvent.class, ExecutionPhaseEvent.class, ExecutionEndEvent.class,
                        MdxStatementEndEvent.class)
                        .result().values(10, 20, 40);
            }
        }

        /**
         * A query cancelled while it fetches ends once, as cancelled: neither the cancel nor a later check of the
         * cancelled execution nor its end announce the end a second time.
         */
        @Test
        void aCancelledQueryEndsOnceAsCancelled() {
            SlowCellSource slow = SlowCellSource
                    .holdingBack();
            try (World world = shop().cellsThrough(slow::around).tracing()) {
                assertThatEvents(world, () -> {
                    RunningQuery query = world.start(CITIES);
                    Await.await(query).untilFetchStarted();
                    query.cancel();
                    query.outcome();
                }).endedTheQueryAs(Execution.State.CANCELED).sent(ExecutionEndEvent.class, 1);
            } finally {
                slow.release();
            }
        }

        /** A query that fails while it runs ends once, as an error and not as done. */
        @Test
        void aFailingQueryEndsOnceAsAnError() {
            try (World world = shop().config("iterationLimit", 2)) {
                assertThatEventsOf(world, "WITH MEMBER [Measures].[S] AS 'Sum([Store].[Store].[City].Members,"
                        + " Sum([Store].[Store].[City].Members, [Measures].[Amount]))' SELECT {[Measures].[S]} ON 0 FROM [Sales]")
                        .endedTheQueryAs(Execution.State.ERROR).sent(ExecutionEndEvent.class, 1);
            }
        }

        @Test
        void theEndCarriesTheStateAndTheCellsTheQueryHadToFetch() {
            try (World world = shop()) {
                assertThatEventsOf(world, CITIES).endedTheQueryAs(Execution.State.DONE).countedMissedCells(3);
            }
        }

        @Test
        void aSecondRunOfTheSameQueryMissesNoCellAtAll() {
            try (World world = shop()) {
                assertThatEventsOf(world, CITIES).countedMissedCells(3);

                assertThatEventsOf(world, CITIES).countedMissedCells(0).endedTheQueryAs(Execution.State.DONE);
            }
        }

        @Test
        void everyQueryBringsItsOwnConnectionAlong() {
            try (World world = shop()) {
                assertThatEvents(world, () -> {
                    world.run(TOTAL);
                    world.run(CITIES);
                }).sent(ConnectionStartEvent.class, 2).sent(ExecutionStartEvent.class, 2)
                        .sent(ExecutionEndEvent.class, 2);
            }
        }
    }

    @Nested
    class WhenAQueryNamesSomethingThatIsNotThere {

        @Test
        void theConnectionAndTheStatementAreAnnouncedButNoQueryIsEverStarted() {
            try (World world = shop()) {
                assertThatEvents(world, () -> assertThat(world.run(NOWHERE).succeeded()).isFalse())
                        .sentInOrder(ConnectionStartEvent.class, MdxStatementStartEvent.class, MdxStatementEndEvent.class);
            }
        }
    }

    @Nested
    class WhatThisProviderAnnouncesAndWhatNot {

        /**
         * The first run leaves three cells to fetch after its first pass: one phase, numbered from 0, that
         * missed them; the end counts that phase. A second run finds every cell and has no phase at all.
         */
        @Test
        void aQueryThatFetchesAnnouncesOnePhaseAndASecondRunNone() {
            try (World world = shop()) {
                var first = assertThatEventsOf(world, CITIES).sent(ExecutionPhaseEvent.class, 1).countedPhases(1);
                ExecutionPhaseEvent phase = first.events().stream().map(EventTrace.Sent::event)
                        .filter(ExecutionPhaseEvent.class::isInstance).map(ExecutionPhaseEvent.class::cast)
                        .findFirst().orElseThrow();
                assertThat(phase.phase()).isZero();
                assertThat(phase.missCount()).isEqualTo(3);
                assertThat(phase.pendingCount()).isEqualTo(3);

                var second = assertThatEventsOf(world, CITIES).sentNo(ExecutionPhaseEvent.class).countedPhases(0);
                ExecutionEndEvent end = second.events().stream().map(EventTrace.Sent::event)
                        .filter(ExecutionEndEvent.class::isInstance).map(ExecutionEndEvent.class::cast)
                        .findFirst().orElseThrow();
                assertThat(end.cellCacheHitCount()).isEqualTo(3);
                assertThat(end.cellCacheMissCount()).isZero();
            }
        }

        @Test
        void aStatementThatOpensIsAnnouncedBeforeItCloses() {
            try (World world = shop()) {
                assertThatEventsOf(world, TOTAL).sent(MdxStatementStartEvent.class, 1)
                        .sent(MdxStatementEndEvent.class, 1);
            }
        }

        @Test
        void aConnectionThatClosesIsAnnounced() {
            try (World world = shop()) {
                Connection connection = world.connection();

                assertThatEvents(world, connection::close).sentInOrder(ConnectionEndEvent.class);
            }
        }
    }
}
