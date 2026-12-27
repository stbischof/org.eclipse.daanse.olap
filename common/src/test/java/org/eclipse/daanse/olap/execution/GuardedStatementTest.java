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

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.sql.Statement;

import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.ExecutionMetadata;
import org.eclipse.daanse.olap.api.execution.GuardedStatement;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * The guard's ownership handshake: after markClosed a cancel must be a
 * pure no-op with NO JDBC call - the pooled connection behind the closed
 * statement may already serve another query, and drivers that cancel by
 * connection id would kill it.
 */
class GuardedStatementTest {

    @Test
    void cancelAfterMarkClosedNeverTouchesJdbc() throws Exception {
        Statement stmt = mock(Statement.class);
        GuardedStatement guard = new GuardedStatement(stmt);

        guard.markClosed();
        guard.cancel();

        verify(stmt, never()).cancel();
    }

    @Test
    void cancelBeforeCloseCancelsExactlyOnce() throws Exception {
        Statement stmt = mock(Statement.class);
        GuardedStatement guard = new GuardedStatement(stmt);

        guard.cancel();
        guard.cancel();
        guard.markClosed();
        guard.cancel();

        verify(stmt, times(1)).cancel();
    }

    @Test
    void throwingDriverCancelIsCrushed() throws Exception {
        Statement stmt = mock(Statement.class);
        doThrow(new RuntimeException("driver dislikes cancel")).when(stmt).cancel();
        GuardedStatement guard = new GuardedStatement(stmt);

        guard.cancel();

        verify(stmt).cancel();
    }

    /** A close that comes while the driver's cancel runs waits for that cancel to end. */
    @Test
    void markClosedWaitsForACancelThatRuns() throws Exception {
        CountDownLatch inCancel = new CountDownLatch(1);
        CountDownLatch letGo = new CountDownLatch(1);
        Statement statement = mock(Statement.class);
        Mockito.doAnswer(call -> {
            inCancel.countDown();
            letGo.await(10, TimeUnit.SECONDS);
            return null;
        }).when(statement).cancel();
        GuardedStatement guard = new GuardedStatement(statement);

        Thread canceller = Thread.ofPlatform().start(guard::cancel);
        inCancel.await(10, TimeUnit.SECONDS);
        Thread closer = Thread.ofPlatform().start(guard::markClosed);
        closer.join(200);
        Assertions.assertThat(closer.isAlive()).as("the close waits for the cancel").isTrue();

        letGo.countDown();
        closer.join(5_000);
        canceller.join(5_000);
        Assertions.assertThat(closer.isAlive()).isFalse();
    }

    /**
     * A driver whose cancel hangs holds up nobody else: while it hangs, another statement registers on the same
     * context, as the cancel runs outside the lock of the list of statements.
     */
    @Test
    void aHangingDriverCancelDoesNotHoldUpTheListOfStatements() throws Exception {
        CountDownLatch inCancel = new CountDownLatch(1);
        CountDownLatch letGo = new CountDownLatch(1);
        Statement hanging = mock(Statement.class);
        Mockito.doAnswer(call -> {
            inCancel.countDown();
            letGo.await(10, TimeUnit.SECONDS);
            return null;
        }).when(hanging).cancel();
        ExecutionContext context = ExecutionContext.root(Optional.empty(),
                ExecutionMetadata.of("test", "test", null, 0));
        context.registerStatement(new GuardedStatement(hanging));

        Thread canceller = Thread.ofPlatform().start(context::cancel);
        inCancel.await(10, TimeUnit.SECONDS);
        Thread registering = Thread.ofPlatform()
                .start(() -> context.registerStatement(new GuardedStatement(mock(Statement.class))));
        registering.join(2_000);
        try {
            Assertions.assertThat(registering.isAlive())
                    .as("registering waits for nobody's cancel").isFalse();
        } finally {
            letGo.countDown();
            canceller.join(5_000);
        }
    }
}
