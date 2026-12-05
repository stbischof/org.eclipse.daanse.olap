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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/**
 * A cell source that holds every fetch back until it is released, giving up without cells as soon as the
 * running query is cancelled or past its time, for a test of cancel and timeout in the middle of loading, as in
 * {@code World.of(catalog, filling).cellsThrough(slow::around)}.
 */
public final class SlowCellSource implements CellSource {

    /** How long a fetch waits at most when nobody releases it and nothing cancels the query. */
    public static final Duration LONGEST_HOLD = Duration.ofSeconds(30);

    private final CountDownLatch released = new CountDownLatch(1);
    private final AtomicInteger started = new AtomicInteger();
    private final AtomicInteger gaveUp = new AtomicInteger();
    private volatile CellSource source;

    /** A source that holds back every fetch until {@link #release()}. */
    public static SlowCellSource holdingBack() {
        return new SlowCellSource();
    }

    /** Takes the cells from {@code delegate} once released; returns this source to put in its place. */
    public CellSource around(CellSource delegate) {
        this.source = delegate;
        return this;
    }

    /** Lets every held and every later fetch through. */
    public void release() {
        released.countDown();
    }

    @Override
    public void fetch(CellQuery query, QueryContext context, CellSink sink) {
        started.incrementAndGet();
        long giveUpAt = System.nanoTime() + LONGEST_HOLD.toNanos();
        try {
            while (!released.await(5, TimeUnit.MILLISECONDS)) {
                if (context.isCancelled()) {
                    gaveUp.incrementAndGet();
                    return;
                }
                if (System.nanoTime() > giveUpAt) {
                    throw new IllegalStateException("The fetch was held back " + LONGEST_HOLD.toSeconds()
                            + " s and never released");
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            gaveUp.incrementAndGet();
            return;
        }
        if (source == null) {
            throw new IllegalStateException("No source to take the cells from; put it in with around(source)");
        }
        source.fetch(query, context, sink);
    }

    /** How many fetches have begun, those still held back included. */
    public int fetchesStarted() {
        return started.get();
    }

    /** How many fetches gave up without cells because their query was cancelled or past its time. */
    public int fetchesGivenUp() {
        return gaveUp.get();
    }
}
