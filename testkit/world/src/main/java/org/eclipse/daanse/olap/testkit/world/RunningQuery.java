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
package org.eclipse.daanse.olap.testkit.world;

import java.sql.SQLException;
import java.time.Duration;
import java.util.OptionalInt;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultView;
import org.opentest4j.AssertionFailedError;

/**
 * An MDX query running on a statement of its own in a thread of its own, to cancel it from the test while it
 * loads, as in {@code RunningQuery q = world.start(mdx); await(q).untilFetchStarted(); q.cancel();}.
 */
public final class RunningQuery {

    /** How long {@link #outcome()} waits for the query to end. */
    public static final Duration LONGEST_WAIT = Duration.ofSeconds(30);

    private final String mdx;
    private final Statement statement;
    private final IntSupplier fetchesStarted;
    private final int fetchesBefore;
    private final CountDownLatch ended = new CountDownLatch(1);
    private volatile QueryOutcome outcome;

    private RunningQuery(Connection connection, String mdx, IntSupplier fetchesStarted) {
        this.mdx = mdx;
        this.statement = connection.createStatement();
        this.fetchesStarted = fetchesStarted;
        this.fetchesBefore = fetchesStarted == null ? 0 : fetchesStarted.getAsInt();
    }

    /** Starts the query; whether it has begun a fetch is unknown, see {@link World#start(String)}. */
    public static RunningQuery start(Connection connection, String mdx) {
        return start(connection, mdx, null);
    }

    /** Starts the query; {@code fetchesStarted} counts the fetches begun at the cell source. */
    public static RunningQuery start(Connection connection, String mdx, IntSupplier fetchesStarted) {
        RunningQuery query = new RunningQuery(connection, mdx, fetchesStarted);
        Thread thread = new Thread(query::run, "running-mdx-query");
        thread.setDaemon(true);
        thread.start();
        return query;
    }

    private void run() {
        long start = System.nanoTime();
        CellSet cellSet = null;
        try {
            cellSet = statement.executeQuery(mdx);
            outcome = QueryOutcome.succeeded(mdx, ResultView.of(cellSet), Duration.ofNanos(System.nanoTime() - start),
                    OptionalInt.empty(), OptionalInt.empty());
        } catch (RuntimeException | Error failure) {
            outcome = QueryOutcome.failed(mdx, failure, Duration.ofNanos(System.nanoTime() - start));
        } finally {
            closeQuietly(cellSet);
            ended.countDown();
        }
    }

    private void closeQuietly(CellSet cellSet) {
        try {
            if (cellSet != null) {
                cellSet.close();
            }
            statement.close();
        } catch (RuntimeException closingFailed) {
        }
    }

    public String mdx() {
        return mdx;
    }

    /** Cancels the query as a client does, through its statement. */
    public RunningQuery cancel() {
        try {
            statement.cancel();
        } catch (SQLException e) {
            throw new IllegalStateException("The query could not be cancelled", e);
        }
        return this;
    }

    public boolean isRunning() {
        return ended.getCount() > 0;
    }

    /** Whether the query has begun a fetch at the cell source since it started. */
    public boolean hasStartedAFetch() {
        if (fetchesStarted == null) {
            throw new IllegalStateException("Nothing counts the fetches of this query; start it with world.start(mdx)"
                    + " over a world that is traced");
        }
        return fetchesStarted.getAsInt() > fetchesBefore;
    }

    /** The outcome, once the query has ended; waits at most {@link #LONGEST_WAIT}. */
    public QueryOutcome outcome() {
        return outcome(LONGEST_WAIT);
    }

    /** The outcome, once the query has ended; fails when it runs longer than {@code limit}. */
    public QueryOutcome outcome(Duration limit) {
        try {
            if (!ended.await(limit.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new AssertionFailedError("The query still runs after " + limit.toMillis() + " ms: " + mdx);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionFailedError("Interrupted while waiting for " + mdx, e);
        }
        return outcome;
    }

    @Override
    public String toString() {
        return (isRunning() ? "running" : "ended, " + outcome) + ": " + mdx;
    }
}
