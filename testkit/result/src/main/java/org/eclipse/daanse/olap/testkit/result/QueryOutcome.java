/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * What running one MDX query gave: the result read into a {@link ResultView} or the failure, the measured run
 * time and, when the engine tells them, the expression cache counters, for example
 * {@code MdxRun.on(connection).mdx(mdx).execute().duration()}.
 */
public final class QueryOutcome {

    static final String TIMEOUT = "QueryTimeoutException";
    static final String CANCELED = "QueryCanceledException";

    private final String mdx;
    private final ResultView view;
    private final Throwable failure;
    private final Duration duration;
    private final OptionalInt expCacheHits;
    private final OptionalInt expCacheMisses;

    private QueryOutcome(String mdx, ResultView view, Throwable failure, Duration duration, OptionalInt expCacheHits,
            OptionalInt expCacheMisses) {
        this.mdx = mdx;
        this.view = view;
        this.failure = failure;
        this.duration = duration;
        this.expCacheHits = expCacheHits;
        this.expCacheMisses = expCacheMisses;
    }

    /**
     * @return the outcome of a query that gave this result
     */
    public static QueryOutcome succeeded(String mdx, ResultView view, Duration duration, OptionalInt expCacheHits,
            OptionalInt expCacheMisses) {
        return new QueryOutcome(mdx, view, null, duration, expCacheHits, expCacheMisses);
    }

    /**
     * @return the outcome of a query that failed with this throwable
     */
    public static QueryOutcome failed(String mdx, Throwable failure, Duration duration) {
        return new QueryOutcome(mdx, null, failure, duration, OptionalInt.empty(), OptionalInt.empty());
    }

    public String mdx() {
        return mdx;
    }

    public boolean succeeded() {
        return failure == null;
    }

    /**
     * @return the result, empty when the query failed
     */
    public Optional<ResultView> view() {
        return Optional.ofNullable(view);
    }

    /**
     * @return what the query failed with, empty when it gave a result
     */
    public Optional<Throwable> failure() {
        return Optional.ofNullable(failure);
    }

    /**
     * @return the time from sending the query to having read its result or its failure
     */
    public Duration duration() {
        return duration;
    }

    public OptionalInt expCacheHits() {
        return expCacheHits;
    }

    public OptionalInt expCacheMisses() {
        return expCacheMisses;
    }

    /**
     * @return the failure and all its causes, outermost first, empty when the query gave a result
     */
    public List<Throwable> causes() {
        List<Throwable> chain = new ArrayList<>();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable t = failure; t != null && seen.add(t); t = t.getCause()) {
            chain.add(t);
        }
        return chain;
    }

    /**
     * @return whether a query timeout ended the query, somewhere in the chain of causes
     */
    public boolean timedOut() {
        return hasCauseNamed(TIMEOUT);
    }

    /**
     * @return whether a cancel ended the query, somewhere in the chain of causes
     */
    public boolean wasCancelled() {
        return hasCauseNamed(CANCELED);
    }

    /**
     * @return whether a throwable of this simple class name is in the chain of causes
     */
    public boolean hasCauseNamed(String simpleClassName) {
        return causes().stream().anyMatch(t -> t.getClass().getSimpleName().equals(simpleClassName));
    }

    /**
     * @return the causes as one line each: simple class name and message
     */
    public String describeFailure() {
        StringBuilder out = new StringBuilder();
        for (Throwable t : causes()) {
            out.append(out.isEmpty() ? "" : "\n  caused by ").append(t.getClass().getSimpleName()).append(": ")
                    .append(t.getMessage());
        }
        return out.toString();
    }

    @Override
    public String toString() {
        return (succeeded() ? "succeeded" : "failed: " + describeFailure()) + " in " + duration.toMillis() + " ms";
    }
}
