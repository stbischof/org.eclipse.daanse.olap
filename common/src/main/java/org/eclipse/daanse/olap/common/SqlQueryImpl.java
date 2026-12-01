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

import java.io.PrintWriter;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import javax.sql.DataSource;

import org.eclipse.daanse.olap.api.query.component.SqlQuery;

/**
 * A SQL statement the guard has checked, run on the data source of the catalog.
 *
 * <p>
 * The connection is read-only while the statement runs, the statement has the SQL timeout
 * of the context, and a result larger than the context's result limit fails rather than
 * returning less. The result set {@link #execute()} returns owns its statement and
 * connection: closing it closes them and gives the connection back as it was taken.
 * </p>
 */
public class SqlQueryImpl implements SqlQuery {

    private final String sql;
    private final DataSource dataSource;
    private final int queryTimeoutSeconds;
    private final int resultLimit;

    public SqlQueryImpl(String sql, DataSource dataSource) {
        this(sql, dataSource, 0, 0);
    }

    /**
     * @param queryTimeoutSeconds the longest the statement may run; 0 or less for no limit
     * @param resultLimit         the most rows the result may have; 0 or less for no limit
     */
    public SqlQueryImpl(String sql, DataSource dataSource, int queryTimeoutSeconds, int resultLimit) {
        this.sql = sql;
        this.dataSource = dataSource;
        this.queryTimeoutSeconds = queryTimeoutSeconds;
        this.resultLimit = resultLimit;
    }

    @Override
    public Object[] getChildren() {
        return null;
    }

    @Override
    public void unparse(PrintWriter pw) {
    }

    @Override
    public void explain(PrintWriter pw) {
    }

    @Override
    public String getSql() {
        return this.sql;
    }

    @Override
    public ResultSet execute() {
        Connection connection = null;
        Statement statement = null;
        boolean wasReadOnly = false;
        try {
            connection = dataSource.getConnection();
            wasReadOnly = connection.isReadOnly();
            connection.setReadOnly(true);
            statement = connection.createStatement();
            if (queryTimeoutSeconds > 0) {
                statement.setQueryTimeout(queryTimeoutSeconds);
            }
            if (resultLimit > 0) {
                // one row more than allowed: reading it fails the query
                statement.setMaxRows(resultLimit + 1);
            }
            ResultSet rows = statement.executeQuery(sql);
            return owning(rows, statement, connection, wasReadOnly, resultLimit);
        } catch (SQLException | RuntimeException e) {
            Exception failure = release(statement, connection, wasReadOnly, e);
            if (failure instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new RuntimeException(failure);
        }
    }

    /**
     * A result set that closes its statement and connection with itself, and fails at the row
     * after the result limit.
     */
    static ResultSet owning(ResultSet rows, Statement statement, Connection connection, boolean wasReadOnly,
            int resultLimit) {
        InvocationHandler handler = new InvocationHandler() {
            private int read;
            private boolean closed;

            @Override
            public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                switch (method.getName()) {
                case "close":
                    if (!closed) {
                        closed = true;
                        Exception failure = null;
                        try {
                            rows.close();
                        } catch (SQLException e) {
                            failure = e;
                        }
                        failure = release(statement, connection, wasReadOnly, failure);
                        if (failure != null) {
                            throw failure;
                        }
                    }
                    return null;
                case "isClosed":
                    return closed || rows.isClosed();
                case "next":
                    boolean more = (boolean) call(method, args);
                    if (more && resultLimit > 0 && ++read > resultLimit) {
                        throw new SQLException("The result has more than " + resultLimit + " rows.");
                    }
                    return more;
                default:
                    return call(method, args);
                }
            }

            private Object call(Method method, Object[] args) throws Throwable {
                try {
                    return method.invoke(rows, args);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            }
        };
        return (ResultSet) Proxy.newProxyInstance(SqlQueryImpl.class.getClassLoader(),
                new Class<?>[] { ResultSet.class }, handler);
    }

    /**
     * Closes the statement, gives the connection its read-only flag back and closes it. A
     * caller may have closed the connection already: then there is nothing left to give back.
     *
     * @param failure the failure so far, or {@code null}
     * @return the first failure, with every later one suppressed in it; {@code null} if none
     */
    static Exception release(Statement statement, Connection connection, boolean wasReadOnly, Exception failure) {
        Exception first = failure;
        if (statement != null) {
            try {
                if (!statement.isClosed()) {
                    statement.close();
                }
            } catch (SQLException e) {
                first = suppress(first, e);
            }
        }
        if (connection != null) {
            try {
                if (!connection.isClosed()) {
                    try {
                        connection.setReadOnly(wasReadOnly);
                    } finally {
                        connection.close();
                    }
                }
            } catch (SQLException e) {
                first = suppress(first, e);
            }
        }
        return first;
    }

    private static Exception suppress(Exception first, Exception next) {
        if (first == null) {
            return next;
        }
        first.addSuppressed(next);
        return first;
    }
}
