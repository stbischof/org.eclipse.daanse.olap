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
 *   SmartCity Jena, Stefan Bischof - initial
 */
package org.eclipse.daanse.olap.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Map;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.execution.AbstractStatement;
import org.junit.jupiter.api.Test;

class ExecuteDurationUtilTest {

    private static Context<?> configured(Map<String, Object> values) {
        Context<?> context = mock(Context.class);
        when(context.getConfig()).thenReturn(new MapContextConfig(() -> values));
        return context;
    }

    /** Loading a catalog, statistics, cache flushes: the engine's own work is not held to the query timeout. */
    @Test
    void theEnginesOwnWorkIsNotHeldToTheQueryTimeout() {
        assertThat(ExecuteDurationUtil.executeDurationValue(configured(Map.of(ConfigConstants.QUERY_TIMEOUT, 1))))
                .as("no execute duration, no limit").isEmpty();
    }

    @Test
    void theEnginesOwnWorkStopsAtTheExecuteDuration() {
        assertThat(ExecuteDurationUtil.executeDurationValue(configured(Map.of(ConfigConstants.QUERY_TIMEOUT, 1,
                ConfigConstants.EXECUTE_DURATION, 5L, ConfigConstants.EXECUTE_DURATION_UNIT, "MINUTES"))))
                .as("the execute duration alone").contains(Duration.ofMinutes(5));
    }

    private static AbstractStatement givenItsOwn(long millis, Context<?> context) {
        AbstractStatement statement = mock(AbstractStatement.class);
        Connection connection = mock(Connection.class);
        when(statement.hasTimeoutOfItsOwn()).thenReturn(true);
        when(statement.getQueryTimeoutMillis()).thenReturn(millis);
        when(statement.getConnection()).thenReturn(connection);
        doReturn(context).when(connection).getContext();
        return statement;
    }

    @Test
    void aShorterTimeOfItsOwnStands() {
        assertThat(ExecuteDurationUtil.budgetOf(givenItsOwn(200, configured(Map.of(ConfigConstants.QUERY_TIMEOUT, 2)))))
                .as("the smaller of the two").contains(Duration.ofMillis(200));
    }

    @Test
    void aLongerTimeOfItsOwnStopsAtTheQueryTimeout() {
        assertThat(ExecuteDurationUtil.budgetOf(givenItsOwn(3_600_000, configured(Map.of(ConfigConstants.QUERY_TIMEOUT, 2)))))
                .as("the smaller of the two").contains(Duration.ofSeconds(2));
    }

    @Test
    void withAQueryTimeoutOfZeroATimeOfItsOwnStands() {
        assertThat(ExecuteDurationUtil.budgetOf(givenItsOwn(3_600_000, configured(Map.of(ConfigConstants.QUERY_TIMEOUT, 0)))))
                .as("no cap").contains(Duration.ofHours(1));
    }
}
