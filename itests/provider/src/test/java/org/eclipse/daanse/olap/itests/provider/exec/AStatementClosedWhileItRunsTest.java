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
package org.eclipse.daanse.olap.itests.provider.exec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A statement closed or run a second time while a first execution waits in its fetch: the first execution
 * still returns its own cell set, and nothing fails with a null pointer.
 */
class AStatementClosedWhileItRunsTest {

    static final String MDX = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";

    /** Holds the first fetch until the test lets it go; every later fetch passes. */
    static final class HeldOnce implements CellSource {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        private final AtomicBoolean first = new AtomicBoolean(true);
        private final CellSource behind;

        HeldOnce(CellSource behind) {
            this.behind = behind;
        }

        @Override
        public void fetch(CellQuery query, QueryContext context, CellSink sink) {
            if (first.compareAndSet(true, false)) {
                started.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            behind.fetch(query, context, sink);
        }
    }

    static World shop() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.level("Country"))).measure("Amount")).build(),
                store -> store.fact("Sales").at("Geo", "DE").value("Amount", 5).add())
                .cellsThrough(HeldOnce::new);
    }

    @Test
    void aCloseDuringTheRunLeavesTheRunItsOwnCellSet() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            try (World world = shop()) {
                HeldOnce held = world.cellSource(HeldOnce.class);
                Statement statement = world.connection().createStatement();
                CompletableFuture<CellSet> running = CompletableFuture.supplyAsync(() -> statement.executeQuery(MDX));
                held.started.await();

                statement.close();
                held.release.countDown();

                assertThat(running.get()).isNotNull();
            }
        });
    }

    @Test
    void aSecondRunDuringTheFirstLetsItGoAndBothGiveTheirOwnCellSet() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            try (World world = shop()) {
                HeldOnce held = world.cellSource(HeldOnce.class);
                Statement statement = world.connection().createStatement();
                CompletableFuture<CellSet> first = CompletableFuture.supplyAsync(() -> statement.executeQuery(MDX));
                held.started.await();

                // the second execute lets the first one's execution go and runs (as ROLAP); start
                // alone still refuses a second one. Other cells than the first: the same ones
                // wait for the first one's held fetch and ran only once the hold gave up after 10 s
                CellSet second = statement.executeQuery(
                        "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[Country].Members} ON 1 FROM [Sales]");
                held.release.countDown();

                assertThat(first.get()).isNotNull();
            }
        });
    }

    /**
     * The second execute lets the first execution go; it does not end it. Ended there, its segment loads were swept and
     * under ROLAP their SQL cancelled while the displaced query still waited on it ("Failed to load segment");
     * the execution ends at its own end.
     */
    @Test
    void aDisplacedExecutionRunsOnUntilItsOwnEnd() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            try (World world = shop()) {
                HeldOnce held = world.cellSource(HeldOnce.class);
                Statement statement = world.connection().createStatement();
                CompletableFuture<CellSet> first = CompletableFuture.supplyAsync(() -> statement.executeQuery(MDX));
                held.started.await();
                ExecutionImpl displaced = (ExecutionImpl) statement.getCurrentExecution();

                // reads no cell: a second run of MDX waits on the first one's held load and only returns once it is done
                statement.executeQuery("WITH MEMBER [Measures].[One] AS 1 SELECT {[Measures].[One]} ON 0 FROM [Sales]");

                assertThat(displaced.isDone()).as("still running after the second execute").isFalse();
                held.release.countDown();
                assertThat(first.get()).isNotNull();
                assertThat(displaced.isDone()).as("ended at its own end").isTrue();
            }
        });
    }

    /**
     * The second run is another query: the first keeps its own. Its result read the statement's query, which the
     * second had set -- one axis where the first has two, an assertion in CellSetImpl.execute.
     */
    @Test
    void aSecondRunOfAnotherQueryLeavesTheFirstItsOwnQuery() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            try (World world = shop()) {
                HeldOnce held = world.cellSource(HeldOnce.class);
                Statement statement = world.connection().createStatement();
                CompletableFuture<CellSet> first = CompletableFuture.supplyAsync(() -> statement.executeQuery(
                        "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[Country].Members} ON 1 FROM [Sales]"));
                held.started.await();

                CellSet second = statement.executeQuery(MDX);
                held.release.countDown();

                assertThat(second.getAxes()).hasSize(1);
                assertThat(first.get().getAxes()).hasSize(2);
            }
        });
    }
}
