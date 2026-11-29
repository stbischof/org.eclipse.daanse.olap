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
package org.eclipse.daanse.olap.provider.core.testkit;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/**
 * A cell source that holds every fetch back until it is released and gives up without a single cell
 * as soon as the running query is cancelled, as in
 * {@code SlowCellSource.holdingBack().around(store)}.
 *
 * <p>This is the source a test of cancel and timeout in the middle of a fetch is written against:
 * the fetch is under way, the query is cancelled, and what the runtime keeps is the question.
 */
public final class SlowCellSource implements CellSource {

    /** How long a fetch waits at most when nobody releases it and nothing cancels the query. */
    public static final Duration LONGEST_HOLD = Duration.ofSeconds(30);

    private final CountDownLatch released = new CountDownLatch(1);
    private final CountDownLatch reached = new CountDownLatch(1);
    private final AtomicInteger started = new AtomicInteger();
    private final AtomicInteger gaveUp = new AtomicInteger();
    private volatile CellSource source;

    private SlowCellSource() {
    }

    /** A source that holds every fetch back until {@link #release()}. */
    public static SlowCellSource holdingBack() {
        return new SlowCellSource();
    }

    /** Takes the cells from {@code delegate} once released; the source to put in its place. */
    public SlowCellSource around(CellSource delegate) {
        this.source = delegate;
        return this;
    }

    /** Lets every held and every later fetch through. */
    public void release() {
        released.countDown();
    }

    /** Waits until a fetch has begun, so that a test cancels while one is under way. */
    public boolean awaitFetch(Duration atMost) throws InterruptedException {
        return reached.await(atMost.toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public void fetch(CellQuery query, QueryContext context, CellSink sink) {
        started.incrementAndGet();
        reached.countDown();
        long giveUpAt = System.nanoTime() + LONGEST_HOLD.toNanos();
        try {
            while (!released.await(5, TimeUnit.MILLISECONDS)) {
                if (context.isCancelled()) {
                    gaveUp.incrementAndGet();
                    return;
                }
                if (System.nanoTime() > giveUpAt) {
                    throw new IllegalStateException(
                            "The fetch was held back " + LONGEST_HOLD.toSeconds() + " s and never released");
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            gaveUp.incrementAndGet();
            return;
        }
        if (source != null) {
            source.fetch(query, context, sink);
        }
    }

    /** How many fetches have begun, those still held back included. */
    public int fetchesStarted() {
        return started.get();
    }

    /** How many fetches gave up without cells because their query was cancelled. */
    public int fetchesGivenUp() {
        return gaveUp.get();
    }
}
