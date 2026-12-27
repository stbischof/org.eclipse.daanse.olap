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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import java.util.Optional;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.monitor.EventBus;
import org.eclipse.daanse.olap.core.AbstractBasicContext;
import org.eclipse.daanse.olap.exceptions.MemoryLimitExceededException;
import org.eclipse.daanse.olap.exceptions.QueryCanceledException;
import org.eclipse.daanse.olap.exceptions.QueryTimeoutException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * An execution has one end state: a cancel is not turned into a timeout or into a plain end, a timeout is
 * reported as one.
 */
class ExecutionEndStateTest {

    static ExecutionImpl running(Duration timeout) {
        // the execution reads its statement as an AbstractStatement
        AbstractStatement statement = mock(AbstractStatement.class, RETURNS_DEEP_STUBS);
        // and its context as an AbstractBasicContext, here one without a segment cache
        AbstractBasicContext<?> context = mock(
                AbstractBasicContext.class);
        Mockito.doReturn(null).when(context).getAggregationManager();
        Mockito.doReturn(mock(EventBus.class)).when(context)
                .getMonitor();
        // the connections first, into locals: a mock call inside a pending doReturn(..).when(..) leaves the
        // stubbing unfinished
        Connection byStatement = statement.getConnection();
        Connection byDaanse = statement.getDaanseConnection();
        Mockito.doReturn(context).when(byStatement).getContext();
        Mockito.doReturn(context).when(byDaanse).getContext();
        ExecutionImpl execution = new ExecutionImpl(statement, Optional.of(timeout));
        execution.start();
        return execution;
    }

    @Test
    void aCancelStaysACancelWhenTheDeadlineHasPassedToo() throws Exception {
        ExecutionImpl execution = running(Duration.ofMillis(1));
        Thread.sleep(5);
        execution.cancel();

        assertThat(execution.isCancelOrTimeout()).isTrue();
        assertThatThrownBy(execution::checkCancelOrTimeout).isInstanceOf(QueryCanceledException.class);
    }

    /** A cancel met on an interrupted thread ends the query as cancelled and leaves the interrupt flag set. */
    @Test
    void aCancelLeavesTheInterruptFlagOfTheThreadSet() {
        ExecutionImpl execution = running(Duration.ofMinutes(5));
        execution.cancel();
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(execution::checkCancelOrTimeout).isInstanceOf(QueryCanceledException.class);
            assertThat(Thread.currentThread().isInterrupted()).as("the flag is set again after the end event").isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void anEndDoesNotOverrideACancel() {
        ExecutionImpl execution = running(Duration.ofMinutes(5));
        execution.cancel();
        execution.end();

        assertThat(execution.isCancelOrTimeout()).isTrue();
        assertThatThrownBy(execution::checkCancelOrTimeout).isInstanceOf(QueryCanceledException.class);
    }

    @Test
    void aPassedDeadlineIsATimeoutAndAnEndKeepsIt() throws Exception {
        ExecutionImpl execution = running(Duration.ofMillis(1));
        Thread.sleep(5);

        assertThatThrownBy(execution::checkCancelOrTimeout).isInstanceOf(QueryTimeoutException.class);
        execution.end();
        assertThat(execution.isCancelOrTimeout()).isTrue();
        assertThatThrownBy(execution::checkCancelOrTimeout).isInstanceOf(QueryTimeoutException.class);
    }

    /**
     * A failed execution ends as ERROR, but it is neither a cancel nor a lack of memory: the check lets its own
     * error reach the caller instead of throwing a memory limit it never hit.
     */
    @Test
    void aFailureEndsAsErrorWithoutPosingAsAMemoryLimit() {
        ExecutionImpl execution = running(Duration.ofMinutes(5));
        execution.fail();

        assertThat(execution.isCancelOrTimeout()).isFalse();
        execution.checkCancelOrTimeout();
        execution.end();
        execution.checkCancelOrTimeout();

        ExecutionImpl starved = running(Duration.ofMinutes(5));
        starved.setOutOfMemory("no room");
        assertThat(starved.isCancelOrTimeout()).isTrue();
        assertThatThrownBy(starved::checkCancelOrTimeout)
                .isInstanceOf(MemoryLimitExceededException.class);
    }

    @Test
    void aRunningExecutionWithinItsDeadlineEndsAsDone() {
        ExecutionImpl execution = running(Duration.ofMinutes(5));
        execution.checkCancelOrTimeout();
        execution.end();
        assertThat(execution.isDone()).isTrue();
        assertThat(execution.isCancelOrTimeout()).isFalse();
    }

    /**
     * A passed deadline and a cancel at the same moment, five hundred times over: whichever wins, the execution has
     * exactly one end state -- every later check throws the same kind, and an end does not change it.
     */
    @Test
    void aDeadlineAndACancelAtTheSameMomentLeaveExactlyOneEndState() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 500; round++) {
                ExecutionImpl execution = running(Duration.ofNanos(1));
                Thread.sleep(0, 50_000);
                CountDownLatch start = new CountDownLatch(1);
                var cancel = pool.submit(() -> {
                    start.await();
                    execution.cancel();
                    return null;
                });
                var check = pool.submit(() -> {
                    start.await();
                    try {
                        execution.checkCancelOrTimeout();
                    } catch (RuntimeException ended) {
                        // either kind, the race decides
                    }
                    return null;
                });
                start.countDown();
                cancel.get();
                check.get();
                Class<?> first = kindOf(execution);
                assertThat(first).as("round " + round).isNotNull();
                assertThat(kindOf(execution)).as("round " + round + ", checked again").isEqualTo(first);
                execution.end();
                assertThat(kindOf(execution)).as("round " + round + ", after the end").isEqualTo(first);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static Class<?> kindOf(ExecutionImpl execution) {
        try {
            execution.checkCancelOrTimeout();
            return null;
        } catch (RuntimeException ended) {
            return ended.getClass();
        }
    }
}
