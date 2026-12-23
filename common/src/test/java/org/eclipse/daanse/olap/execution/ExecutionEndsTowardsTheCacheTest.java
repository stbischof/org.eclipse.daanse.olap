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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.agg.OlapAggregationManager;
import org.eclipse.daanse.olap.api.cache.CacheCommand;
import org.eclipse.daanse.olap.api.cache.OlapSegmentCacheManager;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.monitor.EventBus;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionEndEvent;
import org.eclipse.daanse.olap.core.AbstractBasicContext;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * How an execution ends towards the segment cache: without an aggregation manager nothing is swept; the sweep runs
 * with the ending execution's context; a manager that was shut down does not keep the end from being announced.
 */
class ExecutionEndsTowardsTheCacheTest {

    final AbstractBasicContext<?> context = mock(AbstractBasicContext.class);
    final EventBus monitor = mock(EventBus.class);
    // the execution reads its statement as an AbstractStatement
    final AbstractStatement statement = mock(AbstractStatement.class, RETURNS_DEEP_STUBS);

    ExecutionImpl running() {
        // the connections first, into locals: a mock call inside a pending doReturn(..).when(..) leaves the
        // stubbing unfinished
        Connection byStatement = statement.getConnection();
        Connection byDaanse = statement.getDaanseConnection();
        Mockito.doReturn(context).when(byStatement).getContext();
        Mockito.doReturn(context).when(byDaanse).getContext();
        when(context.getMonitor()).thenReturn(monitor);
        ExecutionImpl execution = new ExecutionImpl(statement, Optional.of(Duration.ofMinutes(5)));
        execution.start();
        return execution;
    }

    @Test
    void withoutAnAggregationManagerTheExecutionEndsAndIsAnnounced() {
        when(context.getAggregationManager()).thenReturn(null);
        ExecutionImpl execution = running();

        assertThatCode(execution::end).doesNotThrowAnyException();
        verify(monitor).accept(any(ExecutionEndEvent.class));
    }

    @Test
    void theSweepRunsWithTheContextOfTheEndingExecution() {
        OlapAggregationManager aggregations = mock(OlapAggregationManager.class, RETURNS_DEEP_STUBS);
        OlapSegmentCacheManager manager = mock(OlapSegmentCacheManager.class, RETURNS_DEEP_STUBS);
        List<ExecutionContext> seen = new ArrayList<>();
        when(manager.execute(any())).thenAnswer(call -> {
            seen.add(((CacheCommand<?>) call.getArgument(0)).getExecutionContext());
            return null;
        });
        when(aggregations.getSegmentCacheManager()).thenReturn(manager);
        when(context.getAggregationManager()).thenReturn(aggregations);
        ExecutionImpl execution = running();

        execution.end();

        assertThat(seen).containsExactly(execution.asContext());
    }

    @Test
    void aManagerThatWasShutDownDoesNotKeepTheEndFromBeingAnnounced() {
        OlapAggregationManager aggregations = mock(OlapAggregationManager.class, RETURNS_DEEP_STUBS);
        OlapSegmentCacheManager manager = mock(OlapSegmentCacheManager.class, RETURNS_DEEP_STUBS);
        when(manager.execute(any())).thenThrow(new IllegalStateException("the cache manager was shut down"));
        when(aggregations.getSegmentCacheManager()).thenReturn(manager);
        when(context.getAggregationManager()).thenReturn(aggregations);
        ExecutionImpl execution = running();

        assertThatCode(execution::end).doesNotThrowAnyException();
        verify(monitor).accept(any(ExecutionEndEvent.class));
    }
}
