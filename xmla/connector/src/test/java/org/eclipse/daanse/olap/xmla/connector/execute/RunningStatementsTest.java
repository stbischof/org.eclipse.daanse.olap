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
package org.eclipse.daanse.olap.xmla.connector.execute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.sql.SQLException;

import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.xmla.model.xmla.Cancel;
import org.eclipse.daanse.xmla.model.xmla.XmlaFactory;
import org.junit.jupiter.api.Test;

/**
 * What a Cancel reaches: the statements of the caller's own session, or of the connection it names there; never what
 * runs in another session.
 *
 * <pre>
 *  session a   connection 1   statement a1
 *  session a   connection 2   statement a2
 *  session b   connection 3   statement b3
 * </pre>
 */
class RunningStatementsTest {

    private final RunningStatements running = new RunningStatements();
    private final Statement a1 = mock(Statement.class);
    private final Statement a2 = mock(Statement.class);
    private final Statement b3 = mock(Statement.class);

    RunningStatementsTest() {
        running.add("a", 1, a1);
        running.add("a", 2, a2);
        running.add("b", 3, b3);
    }

    private static Cancel cancel() {
        return XmlaFactory.eINSTANCE.createCancel();
    }

    @Test
    void aCancelThatNamesNothingCancelsTheCallersSession() throws SQLException {
        assertThat(running.cancel(cancel(), "a")).as("both statements of session a").isEqualTo(2);
        verify(a1).cancel();
        verify(a2).cancel();
        verify(b3, never()).cancel();
    }

    @Test
    void aConnectionNamedCancelsItsStatementOnly() throws SQLException {
        Cancel byConnection = cancel();
        byConnection.setConnectionID(2);
        assertThat(running.cancel(byConnection, "a")).as("the statement of connection 2").isEqualTo(1);
        verify(a2).cancel();
        verify(a1, never()).cancel();
    }

    @Test
    void theConnectionMinusOneIsTheCurrentOne() throws SQLException {
        Cancel current = cancel();
        current.setConnectionID(-1);
        assertThat(running.cancel(current, "a")).as("the caller's session").isEqualTo(2);
        verify(b3, never()).cancel();
    }

    @Test
    void anotherSessionsCommandsAreLeftRunning() throws SQLException {
        Cancel bySession = cancel();
        bySession.setSessionID("b");
        assertThat(running.cancel(bySession, "a")).as("nothing of session b").isZero();
        Cancel byConnection = cancel();
        byConnection.setConnectionID(3);
        assertThat(running.cancel(byConnection, "a")).as("nor its connection").isZero();
        verify(b3, never()).cancel();
    }

    @Test
    void aCancelOutsideASessionCancelsNothing() throws SQLException {
        assertThat(running.cancel(cancel(), null)).as("no session to cancel").isZero();
        verify(a1, never()).cancel();
        verify(b3, never()).cancel();
    }

    @Test
    void aCancelBySpidCancelsNothing() throws SQLException {
        Cancel bySpid = cancel();
        bySpid.setSPID(7);
        assertThat(running.cancel(bySpid, "a")).as("no number of this server").isZero();
        verify(a1, never()).cancel();
    }

    @Test
    void aStatementAlreadyOverIsNoFailure() throws SQLException {
        doThrow(new SQLException("over")).when(a1).cancel();
        assertThat(running.cancel(cancel(), "a")).as("the one still running").isEqualTo(1);
    }

    @Test
    void aStatementTakenOffTheListIsNotCancelled() throws SQLException {
        RunningStatements alone = new RunningStatements();
        Statement over = mock(Statement.class);
        alone.remove(alone.add("a", 1, over));
        assertThat(alone.cancel(cancel(), "a")).as("nothing runs").isZero();
        verify(over, never()).cancel();
    }
}
