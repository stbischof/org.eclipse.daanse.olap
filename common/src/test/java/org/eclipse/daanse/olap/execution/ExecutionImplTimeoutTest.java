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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.execution;

import java.sql.Statement;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.GuardedStatement;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import java.util.Optional;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.monitor.EventBus;
import org.eclipse.daanse.olap.exceptions.MemoryLimitExceededException;
import org.eclipse.daanse.olap.exceptions.QueryCanceledException;
import org.eclipse.daanse.olap.exceptions.QueryTimeoutException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The query timeout, at the one place that decides it:
 * {@link ExecutionImpl#checkCancelOrTimeout()} for the evaluator and
 * {@link ExecutionImpl#isCancelOrTimeout()} for the shepherd threads.
 *
 * <p>
 * These cases drive {@code ExecutionImpl} directly, without a database, a
 * catalog or MDX. A timeout test that needs a slow query is a test that can only
 * fail slowly and flakily.
 * </p>
 */
class ExecutionImplTimeoutTest {

    /**
     * A statement whose connection and context answer just enough for
     * {@link ExecutionImpl#start()} to fire its monitor event.
     */
    private static AbstractStatement statement() {
        AbstractStatement statement = mock(AbstractStatement.class);
        Connection connection = mock(Connection.class);
        Context<?> context = mock(Context.class);
        EventBus monitor = mock(EventBus.class);
        lenient().when(statement.getDaanseConnection()).thenReturn(connection);
        lenient().doReturn(context).when(connection).getContext();
        lenient().when(context.getName()).thenReturn("test");
        lenient().when(context.getMonitor()).thenReturn(monitor);
        return statement;
    }

    private static ExecutionImpl started(Optional<Duration> budget) {
        ExecutionImpl execution = new ExecutionImpl(statement(), budget);
        execution.start();
        return execution;
    }

    /**
     * Sleeps past a deadline. Uses a budget of a few milliseconds and waits
     * noticeably longer, so the case does not depend on clock resolution.
     */
    private static void waitPastDeadline() throws InterruptedException {
        Thread.sleep(50);
    }

    @Test
    @DisplayName("An execution past its budget throws QueryTimeoutException")
    void timeoutFires() throws InterruptedException {
        ExecutionImpl execution = started(Optional.of(Duration.ofMillis(5)));

        waitPastDeadline();

        assertThatThrownBy(execution::checkCancelOrTimeout)
                .isInstanceOf(QueryTimeoutException.class)
                .hasMessageContaining("seconds");
        // The execution is in state TIMEOUT, which is observable only through this.
        assertThat(execution.isCancelOrTimeout()).isTrue();
    }

    @Test
    @DisplayName("After the timeout the shepherd's isCancelOrTimeout() agrees")
    void shepherdSeesTheTimeout() throws InterruptedException {
        ExecutionImpl execution = started(Optional.of(Duration.ofMillis(5)));

        waitPastDeadline();

        // This is what RolapResultShepherd polls: it has to see the expiry without
        // checkCancelOrTimeout() having run first.
        assertThat(execution.isCancelOrTimeout()).as("expired").isTrue();
    }

    @Test
    @DisplayName("No budget means no timeout")
    void noBudgetNeverTimesOut() throws InterruptedException {
        ExecutionImpl execution = started(Optional.empty());

        waitPastDeadline();

        assertThatCode(execution::checkCancelOrTimeout).doesNotThrowAnyException();
        assertThat(execution.isCancelOrTimeout()).isFalse();
    }

    /**
     * {@code queryTimeout = 0} means "no limit". It must not reach this class as a
     * present {@code Duration.ZERO}, which would expire every query on its first
     * cell.
     */
    @Test
    @DisplayName("A zero budget means no limit, not an expired one")
    void zeroBudgetMeansNoLimit() throws InterruptedException {
        ExecutionImpl execution = started(Optional.of(Duration.ZERO));

        waitPastDeadline();

        assertThatCode(execution::checkCancelOrTimeout).doesNotThrowAnyException();
        assertThat(execution.isCancelOrTimeout()).isFalse();
    }

    @Test
    @DisplayName("A negative budget is treated like none")
    void negativeBudgetMeansNoLimit() throws InterruptedException {
        ExecutionImpl execution = started(Optional.of(Duration.ofMillis(-1)));

        waitPastDeadline();

        assertThatCode(execution::checkCancelOrTimeout).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Within its budget an execution is untouched")
    void withinBudgetDoesNotTimeOut() {
        ExecutionImpl execution = started(Optional.of(Duration.ofMinutes(5)));

        assertThatCode(execution::checkCancelOrTimeout).doesNotThrowAnyException();
        assertThat(execution.isCancelOrTimeout()).isFalse();
    }

    /**
     * cancel() runs the per-statement JDBC cancel round-trips OUTSIDE
     * stateLock: the shepherd's single timer thread polls
     * isCancelOrTimeout() - which takes that lock - for every running
     * query, and one cancel against a wedged database must not suspend
     * timeout enforcement server-wide. Red while cancelSqlStatements ran
     * inside the synchronized block.
     */
    @Test
    void blockedStatementCancelDoesNotStallStatePolling() throws Exception {
        ExecutionImpl execution = started(Optional.empty());
        Statement blocked = mock(Statement.class);
        CountDownLatch cancelEntered =
            new CountDownLatch(1);
        CountDownLatch release =
            new CountDownLatch(1);
        doAnswer(inv -> {
            cancelEntered.countDown();
            release.await(10, TimeUnit.SECONDS);
            return null;
        }).when(blocked).cancel();
        execution.asContext().registerStatement(
            new GuardedStatement(blocked));

        Thread canceller = new Thread(execution::cancel);
        canceller.start();
        try {
            assertThat(cancelEntered.await(5, TimeUnit.SECONDS)).isTrue();

            // while the cancel round-trip hangs, the state poll must answer
            long before = System.nanoTime();
            boolean state = execution.isCancelOrTimeout();
            long elapsedMillis = (System.nanoTime() - before) / 1_000_000;

            assertThat(state).isTrue();
            assertThat(elapsedMillis)
                .as("isCancelOrTimeout must not queue behind a hung JDBC cancel")
                .isLessThan(2_000);
        } finally {
            release.countDown();
            canceller.join(TimeUnit.SECONDS.toMillis(10));
        }
    }

    @Test
    @DisplayName("an execution short of memory fails the check with the message it was given")
    void shortOfMemoryFailsWithTheMessage() {
        ExecutionImpl execution = started(Optional.empty());
        execution.setOutOfMemory("used 9 of 10");

        assertThatThrownBy(execution::checkCancelOrTimeout)
                .isInstanceOf(MemoryLimitExceededException.class)
                .hasMessageContaining("used 9 of 10");
    }

    @Test
    @DisplayName("a cancel ends the check and leaves the interrupt flag of the thread set")
    void aCancelKeepsTheInterruptFlag() {
        ExecutionImpl execution = started(Optional.empty());
        execution.cancel();
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(execution::checkCancelOrTimeout)
                    .isInstanceOf(QueryCanceledException.class);
            assertThat(Thread.currentThread().isInterrupted()).as("the flag is set again").isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    @DisplayName("an execution made inside another inherits its cancel")
    void aChildInheritsTheCancelOfItsParent() {
        ExecutionImpl parent = started(Optional.empty());
        ExecutionImpl child = ExecutionContext.where(parent.asContext(),
                () -> new ExecutionImpl(statement(), Optional.empty()));
        child.start();
        parent.cancel();

        assertThatThrownBy(child::checkCancelOrTimeout)
                .isInstanceOf(QueryCanceledException.class);
    }

    @Test
    @DisplayName("an execution made inside another inherits its time limit")
    void aChildInheritsTheTimeLimitOfItsParent() throws InterruptedException {
        ExecutionImpl parent = started(Optional.of(Duration.ofNanos(1)));
        ExecutionImpl child = ExecutionContext.where(parent.asContext(),
                () -> new ExecutionImpl(statement(), Optional.empty()));
        child.start();
        waitPastDeadline();

        assertThatThrownBy(child::checkCancelOrTimeout).isInstanceOf(QueryTimeoutException.class);
    }

    /**
     * The clock and the timer tell the same end. A source asks the clock
     * ({@link ExecutionImpl#isCancelOrTimeout()}) and gives up at the deadline; were the engine's check after
     * the fetch to read only the flag the timer sets, which runs late under load, the engine would start
     * another pass and ask the source again. The JDK's delay scheduler has one thread: held here, the
     * deadline's timer waits behind it, as it does on a loaded machine.
     */
    @Test
    @DisplayName("A deadline the clock has passed stops the execution while its timer is late")
    void aDeadlineTheClockHasPassedStopsTheExecutionWhileItsTimerIsLate() throws InterruptedException {
        CountDownLatch timerHeld = new CountDownLatch(1);
        CountDownLatch timerFree = new CountDownLatch(1);
        CompletableFuture.runAsync(() -> {
            timerHeld.countDown();
            try {
                timerFree.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, CompletableFuture.delayedExecutor(0, TimeUnit.MILLISECONDS, Runnable::run));
        try {
            assertThat(timerHeld.await(5, TimeUnit.SECONDS)).as("the delay scheduler is held").isTrue();
            ExecutionImpl execution = started(Optional.of(Duration.ofMillis(5)));

            waitPastDeadline();

            assertThat(execution.isCancelOrTimeout()).as("the source's view").isTrue();
            assertThatThrownBy(execution::checkCancelOrTimeout).as("the engine's view")
                    .isInstanceOf(QueryTimeoutException.class);
        } finally {
            timerFree.countDown();
        }
    }
}
