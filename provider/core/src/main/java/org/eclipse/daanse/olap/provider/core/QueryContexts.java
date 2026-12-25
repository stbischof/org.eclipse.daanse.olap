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
package org.eclipse.daanse.olap.provider.core;

import java.time.Instant;
import java.util.Optional;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.common.ExecuteDurationUtil;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/** The running query as a cell or member source sees it, for every context that runs one. */
public final class QueryContexts {

    private QueryContexts() {
    }

    /**
     * The query of {@code execution}: cancelled when the execution is, and with the moment the budget of
     * {@code executeDuration} runs out as its deadline, read off the context's clock; without that setting the
     * query has all the time and the deadline is empty.
     */
    public static QueryContext of(Execution execution) {
        Context<?> context = execution.getDaanseStatement().getDaanseConnection().getContext();
        final Instant runsOutAt = ExecuteDurationUtil.executeDurationValue(context)
                .map(budget -> context.clock().instant().minus(execution.getElapsedMillis()).plus(budget))
                .orElse(null);
        return new QueryContext() {
            @Override
            public boolean isCancelled() {
                return execution.isCancelOrTimeout();
            }

            @Override
            public Optional<Instant> deadline() {
                return Optional.ofNullable(runsOutAt);
            }
        };
    }
}
