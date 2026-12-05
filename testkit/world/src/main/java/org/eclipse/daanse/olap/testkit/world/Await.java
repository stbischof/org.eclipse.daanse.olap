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

import java.time.Duration;
import java.util.Objects;
import java.util.function.Predicate;

import org.opentest4j.AssertionFailedError;

/**
 * Waits for a running query to reach a point, asking again and again within a time limit, as in
 * {@code await(query).atMost(Duration.ofSeconds(2)).untilFetchStarted()}.
 */
public final class Await {

    private final RunningQuery query;
    private final Duration limit;
    private final Duration interval;

    private Await(RunningQuery query, Duration limit, Duration interval) {
        this.query = Objects.requireNonNull(query, "query");
        this.limit = limit;
        this.interval = interval;
    }

    /** Waits for this query, at most 10 s, asking every 5 ms. */
    public static Await await(RunningQuery query) {
        return new Await(query, Duration.ofSeconds(10), Duration.ofMillis(5));
    }

    public Await atMost(Duration newLimit) {
        return new Await(query, newLimit, interval);
    }

    public Await every(Duration newInterval) {
        return new Await(query, limit, newInterval);
    }

    /** Until the query has begun a fetch at the cell source. */
    public RunningQuery untilFetchStarted() {
        return until(RunningQuery::hasStartedAFetch, "a fetch to start");
    }

    /** Until the query has ended, with a result or a failure. */
    public RunningQuery untilEnded() {
        return until(q -> !q.isRunning(), "the query to end");
    }

    /** Until the condition holds; fails with {@code what} when the time is up. */
    public RunningQuery until(Predicate<RunningQuery> condition, String what) {
        long end = System.nanoTime() + limit.toNanos();
        while (!condition.test(query)) {
            if (System.nanoTime() > end) {
                throw new AssertionFailedError("waited " + limit.toMillis() + " ms for " + what + ", the query is "
                        + query);
            }
            try {
                Thread.sleep(interval.toMillis(), interval.toNanosPart() % 1_000_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionFailedError("interrupted while waiting for " + what, e);
            }
        }
        return query;
    }
}
