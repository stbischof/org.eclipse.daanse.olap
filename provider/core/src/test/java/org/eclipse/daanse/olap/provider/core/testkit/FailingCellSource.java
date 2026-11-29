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

import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/**
 * A cell source whose every fetch fails, so that a test can say what the runtime does with a backend
 * that is down, as in {@code FailingCellSource.saying("the warehouse is unreachable")}.
 */
public final class FailingCellSource implements CellSource {

    private final Supplier<RuntimeException> failure;
    private final AtomicInteger started = new AtomicInteger();

    private FailingCellSource(Supplier<RuntimeException> failure) {
        this.failure = failure;
    }

    /** Fails every fetch with an {@link IllegalStateException} carrying this message. */
    public static FailingCellSource saying(String message) {
        Objects.requireNonNull(message, "message");
        return new FailingCellSource(() -> new IllegalStateException(message));
    }

    /** Fails every fetch with an exception made anew for each of them. */
    public static FailingCellSource throwing(Supplier<RuntimeException> failure) {
        return new FailingCellSource(Objects.requireNonNull(failure, "failure"));
    }

    @Override
    public void fetch(CellQuery query, QueryContext context, CellSink sink) {
        started.incrementAndGet();
        throw failure.get();
    }

    /** How many fetches were asked for and failed. */
    public int fetchesFailed() {
        return started.get();
    }
}
