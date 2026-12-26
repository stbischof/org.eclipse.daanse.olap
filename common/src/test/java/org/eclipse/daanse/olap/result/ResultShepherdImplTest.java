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
package org.eclipse.daanse.olap.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.exceptions.QueryCanceledException;
import org.eclipse.daanse.olap.exceptions.ResourceLimitExceededException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The shepherd runs a query in a pool of fixed size, refuses when the pool is full naming the size and the
 * key, cancels a canceled or timed-out task from its timer, keeps the interrupt flag, and stops with shutdown.
 */
class ResultShepherdImplTest {

    final ResultShepherdImpl shepherd = new ResultShepherdImpl(10, TimeUnit.MILLISECONDS, 1);

    @AfterEach
    void stop() {
        shepherd.shutdown();
    }

    @Test
    void aSecondQueryWaitsForTheOnlyThreadInsteadOfBeingRefused() throws Exception {
        // the pool has a fixed size and an unbounded queue: a query beyond it waits, it is not refused
        CountDownLatch holding = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread occupant = Thread.ofPlatform().start(() -> shepherd.shepherdExecution(mock(Execution.class), () -> {
            holding.countDown();
            release.await();
            return mock(Result.class);
        }));
        holding.await();
        Result second = mock(Result.class);
        AtomicReference<Result> answer = new AtomicReference<>();
        Thread waiting = Thread.ofPlatform().start(() -> answer.set(shepherd.shepherdExecution(mock(Execution.class),
                () -> second)));
        waiting.join(200);
        assertThat(answer.get()).as("still queued behind the first").isNull();

        release.countDown();
        occupant.join();
        waiting.join(5_000);
        assertThat(answer.get()).isSameAs(second);
    }

    @Test
    void theTimerCancelsATaskWhoseExecutionWasCanceled() throws Exception {
        Execution canceled = mock(Execution.class);
        when(canceled.isCancelOrTimeout()).thenReturn(true);
        doThrow(new QueryCanceledException()).when(canceled).checkCancelOrTimeout();
        CountDownLatch never = new CountDownLatch(1);

        assertThatThrownBy(() -> shepherd.shepherdExecution(canceled, () -> {
            never.await();
            return mock(Result.class);
        })).isInstanceOf(QueryCanceledException.class);
        never.countDown();
    }

    @Test
    void anInterruptionIsReportedAndTheFlagStaysSet() throws Exception {
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicReference<Boolean> flag = new AtomicReference<>();
        CountDownLatch never = new CountDownLatch(1);
        Thread caller = Thread.ofPlatform().start(() -> {
            try {
                shepherd.shepherdExecution(mock(Execution.class), () -> {
                    never.await();
                    return mock(Result.class);
                });
            } catch (Throwable t) {
                thrown.set(t);
            }
            flag.set(Thread.currentThread().isInterrupted());
        });
        Thread.sleep(50);
        caller.interrupt();
        caller.join();
        never.countDown();

        assertThat(thrown.get()).isInstanceOf(OlapRuntimeException.class);
        assertThat(thrown.get().getCause()).isInstanceOf(InterruptedException.class);
        assertThat(flag.get()).isTrue();
    }

    @Test
    void afterShutdownAQueryIsRefusedNamingThePoolSizeAndItsKey() {
        shepherd.shutdown();
        assertThatThrownBy(() -> shepherd.shepherdExecution(mock(Execution.class), () -> mock(Result.class)))
                .isInstanceOf(OlapRuntimeException.class).hasMessageContaining("(1)")
                .hasMessageContaining("connectionShepherdNbThreads");
    }

    /**
     * What reaches the caller when the query fails, by the chain of causes: a resource limit anywhere in the chain
     * first, then an engine exception, then a runtime exception or an error as it is, and anything else wrapped in
     * an engine exception. Every failure cancels the statements of the execution and lets it report a cancel or a
     * timeout first.
     */
    @Test
    void theCallerGetsTheFirstMeaningfulCauseOfTheChain() {
        ResourceLimitExceededException limit = new ResourceLimitExceededException("too many");
        OlapRuntimeException engine = new OlapRuntimeException("engine");
        IllegalStateException plain = new IllegalStateException("plain");
        AssertionError error = new AssertionError("error");
        Exception checked = new Exception("checked");
        Object[][] table = {
                { new RuntimeException("outer", limit), limit },
                { new RuntimeException("outer", engine), engine },
                { new OlapRuntimeException("wrapper", limit), limit },
                { plain, plain },
                { error, error } };
        for (Object[] row : table) {
            Throwable thrown = (Throwable) row[0];
            Execution execution = mock(Execution.class);
            assertThatThrownBy(() -> shepherd.shepherdExecution(execution, () -> {
                if (thrown instanceof Error e) {
                    throw e;
                }
                throw (Exception) thrown;
            })).as(thrown.toString()).isSameAs(row[1]);
            verify(execution).cancelSqlStatements();
            verify(execution).checkCancelOrTimeout();
        }
        assertThatThrownBy(() -> shepherd.shepherdExecution(mock(Execution.class), () -> {
            throw checked;
        })).isExactlyInstanceOf(OlapRuntimeException.class).hasCause(checked);
    }

    @Test
    void aCancelReportedByTheExecutionWinsOverTheCauseOfTheFailure() {
        Execution execution = mock(Execution.class);
        QueryCanceledException canceled = new QueryCanceledException("canceled");
        doThrow(canceled).when(execution).checkCancelOrTimeout();

        assertThatThrownBy(() -> shepherd.shepherdExecution(execution, () -> {
            throw new IllegalStateException("inner");
        })).isSameAs(canceled);
    }
}
