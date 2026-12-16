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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;

/**
 * A checked SQL statement runs read-only, with the context's timeout and result limit, and the
 * result set it returns gives back its statement and connection when it is closed.
 */
class SqlQueryImplTest {

    private DataSource dataSource;
    private Connection connection;
    private Statement statement;
    private ResultSet rows;

    @BeforeEach
    void setUp() throws SQLException {
        dataSource = mock(DataSource.class);
        connection = mock(Connection.class);
        statement = mock(Statement.class);
        rows = mock(ResultSet.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(rows);
    }

    @Test
    void theStatementRunsReadOnlyWithTheTimeoutAndClosingTheRowsReleasesEverything() throws SQLException {
        when(connection.isReadOnly()).thenReturn(false);
        ResultSet result = new SqlQueryImpl("SELECT 1", dataSource, 20, 0).execute();

        verify(connection).setReadOnly(true);
        verify(statement).setQueryTimeout(20);
        verify(statement, never()).setMaxRows(ArgumentMatchers.anyInt());
        verify(connection, never()).close();

        result.close();
        InOrder order = inOrder(rows, statement, connection);
        order.verify(rows).close();
        order.verify(statement).close();
        order.verify(connection).setReadOnly(false);
        order.verify(connection).close();
        assertThat(result.isClosed()).isTrue();
        result.close();
        verify(connection).close();
    }

    @Test
    void aResultLargerThanTheLimitFailsRatherThanReturningLess() throws SQLException {
        when(rows.next()).thenReturn(true, true, true, false);
        ResultSet result = new SqlQueryImpl("SELECT 1", dataSource, 0, 2).execute();
        verify(statement).setMaxRows(3);
        assertThat(result.next()).isTrue();
        assertThat(result.next()).isTrue();
        assertThatThrownBy(result::next).isInstanceOf(SQLException.class).hasMessageContaining("more than 2");
    }

    @Test
    void aFailingStatementReleasesTheConnection() throws SQLException {
        when(statement.executeQuery(anyString())).thenThrow(new SQLException("boom"));
        assertThatThrownBy(() -> new SqlQueryImpl("SELECT 1", dataSource, 0, 0).execute())
                .hasRootCauseMessage("boom");
        verify(statement).close();
        verify(connection).setReadOnly(false);
        verify(connection).close();
    }

    /** A caller that closed the connection first, as the XMLA connector does, closes the rows without a failure. */
    @Test
    void closingTheRowsAfterTheConnectionFailsNothing() throws SQLException {
        ResultSet result = new SqlQueryImpl("SELECT 1", dataSource, 0, 0).execute();
        when(connection.isClosed()).thenReturn(true);
        when(statement.isClosed()).thenReturn(true);
        result.close();
        verify(rows).close();
        verify(connection, never()).setReadOnly(false);
        verify(connection, never()).close();
    }

    /**
     * A driver that cannot make an open connection read-only (DuckDB refuses any change of the flag) says so with a
     * feature it does not support: the checked statement still runs, and releasing the connection leaves the flag the
     * driver kept alone.
     */
    @Test
    void aDriverThatCannotMakeTheConnectionReadOnlyStillRunsTheCheckedStatement() throws SQLException {
        doThrow(new SQLFeatureNotSupportedException("Can't change read-only status on connection level."))
                .when(connection).setReadOnly(true);
        ResultSet result = new SqlQueryImpl("SELECT 1", dataSource, 20, 0).execute();

        verify(statement).executeQuery("SELECT 1");
        result.close();
        verify(connection, never()).setReadOnly(false);
        verify(connection).close();
    }

    /** A refusal told by its SQL state, class 0A (feature not supported), is the same refusal. */
    @Test
    void aRefusalToldByItsSqlStateIsTheSameRefusal() throws SQLException {
        doThrow(new SQLException("read-only cannot be changed here", "0A000")).when(connection).setReadOnly(true);
        ResultSet result = new SqlQueryImpl("SELECT 1", dataSource, 0, 0).execute();

        verify(statement).executeQuery("SELECT 1");
        result.close();
        verify(connection, never()).setReadOnly(false);
    }

    /** Any other failure of asking for read-only is no refusal: the statement does not run, the connection goes back. */
    @Test
    void anyOtherFailureOfAskingForReadOnlyStopsTheStatement() throws SQLException {
        doThrow(new SQLException("connection lost", "08006")).when(connection).setReadOnly(true);
        assertThatThrownBy(() -> new SqlQueryImpl("SELECT 1", dataSource, 0, 0).execute())
                .hasRootCauseMessage("connection lost");
        verify(connection, never()).createStatement();
        verify(connection, never()).setReadOnly(false);
        verify(connection).close();
    }

    /** A connection that is read-only already is neither asked again nor changed back. */
    @Test
    void aConnectionReadOnlyAlreadyIsLeftAsItIs() throws SQLException {
        when(connection.isReadOnly()).thenReturn(true);
        ResultSet result = new SqlQueryImpl("SELECT 1", dataSource, 0, 0).execute();

        verify(statement).executeQuery("SELECT 1");
        result.close();
        verify(connection, never()).setReadOnly(ArgumentMatchers.anyBoolean());
        verify(connection).close();
    }
}
