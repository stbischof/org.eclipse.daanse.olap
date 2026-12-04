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
package org.eclipse.daanse.olap.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.common.ConfigConstants;
import org.eclipse.daanse.olap.common.ExecuteDurationUtil;
import org.eclipse.daanse.olap.common.MapContextConfig;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.execution.StatementImpl;
import org.junit.jupiter.api.Test;

/** A cell or member source is told the deadline its execution stops at. */
class QueryContextsTest {

    private static final Instant NOON = Instant.parse("2026-12-04T12:00:00Z");

    private static StatementImpl aStatementUnder(Map<String, Object> values) {
        Connection connection = mock(Connection.class);
        Context<?> context = mock(Context.class);
        doReturn(context).when(connection).getContext();
        when(context.getConfig()).thenReturn(new MapContextConfig(() -> values));
        when(context.clock()).thenReturn(Clock.fixed(NOON, ZoneOffset.UTC));
        return new StatementImpl(connection);
    }

    @Test
    void aStatementOfACallerIsToldTheQueryTimeout() {
        StatementImpl statement = aStatementUnder(Map.of(ConfigConstants.QUERY_TIMEOUT, 1));

        assertThat(QueryContexts.of(new ExecutionImpl(statement, ExecuteDurationUtil.budgetOf(statement))).deadline())
                .as("the second the execution stops at").contains(NOON.plusSeconds(1));
    }

    @Test
    void aShorterExecuteDurationIsTheDeadline() {
        StatementImpl statement = aStatementUnder(Map.of(ConfigConstants.EXECUTE_DURATION, 5000L));

        assertThat(QueryContexts.of(new ExecutionImpl(statement, ExecuteDurationUtil.budgetOf(statement))).deadline())
                .as("five seconds, below the twenty of the query timeout").contains(NOON.plusSeconds(5));
    }

    @Test
    void theEnginesOwnWorkHasNoDeadline() {
        StatementImpl statement = aStatementUnder(Map.of(ConfigConstants.QUERY_TIMEOUT, 1));
        ExecutionImpl ownWork = new ExecutionImpl(statement,
                ExecuteDurationUtil.executeDurationValue(statement.getConnection().getContext()));

        assertThat(QueryContexts.of(ownWork).deadline()).as("no execute duration, no deadline").isEmpty();
    }
}
