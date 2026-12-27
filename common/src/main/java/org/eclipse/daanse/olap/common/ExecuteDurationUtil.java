/*
 * Copyright (c) 2025 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena, Stefan Bischof - initial
 *
 */
package org.eclipse.daanse.olap.common;

import java.time.Duration;
import java.util.Optional;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.execution.AbstractStatement;

public class ExecuteDurationUtil {

    /**
     * How long the engine's own work may run -- loading a catalog, statistics, cache flushes: the configured
     * {@code executeDuration}, empty when it is 0.
     */
    public static Optional<Duration> executeDurationValue(Context<?> context) {
        long duration = context.getConfig().executeDuration();
        if (duration <= 0) {
            return Optional.empty();
        }
        return Optional.of(Duration.of(duration, context.getConfig().executeDurationUnit().toChronoUnit()));
    }

    /**
     * How long a statement a caller sent may run: the smaller of {@code executeDuration} and the statement's time,
     * its own when it was given one, never past {@code queryTimeout}; a value of 0 sets no limit.
     */
    public static Optional<Duration> budgetOf(Statement statement) {
        Context<?> context = statement.getConnection().getContext();
        Optional<Duration> budget = smaller(executeDurationValue(context), statement.getQueryTimeoutMillis());
        if (statement instanceof AbstractStatement own && own.hasTimeoutOfItsOwn()) {
            budget = smaller(budget, context.getConfig().queryTimeout() * 1000L);
        }
        return budget;
    }

    private static Optional<Duration> smaller(Optional<Duration> budget, long millis) {
        if (millis <= 0) {
            return budget;
        }
        Duration limit = Duration.ofMillis(millis);
        return Optional.of(budget.filter(b -> b.compareTo(limit) < 0).orElse(limit));
    }

}
