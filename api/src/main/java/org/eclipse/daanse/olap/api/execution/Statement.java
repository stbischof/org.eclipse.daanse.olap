/*
* Copyright (c) 2022 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.api.execution;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

import org.eclipse.daanse.olap.api.calc.profile.ProfileHandler;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.api.result.CellSet;

public interface Statement {

    Connection getConnection();

    CellSet executeQuery(String statement);

    CellSet executeQuery(Query query);

    ResultSet executeQuery(String statement, Optional<String> tabFields, int[] rowCountSlot);

    ResultSet executeQuery(QueryComponent queryComponent, Optional<String> tabFields, int[] rowCountSlot);

    Query getQuery();

    /**
     * Closes this statement.
     */
    void close();

    /**
     * Returns this statement's schema reader.
     *
     * @return Schema reader, not null
     */
    CatalogReader getCatalogReader();

    /**
     * Returns this statement's Catalog.
     *
     * @return Catalog, not null
     */
    Catalog getCatalog();

    /**
     * Returns this statement's connection.
     *
     * @return connection
     */
    Connection getDaanseConnection();

    void setQuery(Query query);

    /**
     * Enables profiling.
     *
     * Profiling information will be sent to the given writer when
     * org.eclipse.daanse.olap.api.result.Result#close() is called.
     *
     * If profileHandler is null, disables profiling.
     *
     * @param profileHandler Writer to which to send profiling information
     */
    void enableProfiling(ProfileHandler profileHandler);

    ProfileHandler getProfileHandler();

    /**
     * Returns the query timeout of this statement, in milliseconds.
     *
     * Zero means no timeout.
     *
     * Contrast with JDBC's java.sql.Statement#getQueryTimeout() method, which uses
     * an {@code int} value and a granularity of seconds.
     *
     * @return Timeout in milliseconds
     */
    long getQueryTimeoutMillis();

    /**
     * Gives this statement a time of its own, in milliseconds, before the query it will run is
     * started; it counts up to the configured queryTimeout. Zero means none of its own.
     *
     * <p>A statement that has no budget of its own keeps the one its context is configured with and
     * ignores this; {@link #getQueryTimeoutMillis()} then still answers what it had, which is how a
     * caller finds out rather than assuming it was taken.
     *
     * @param millis Timeout in milliseconds, zero for none
     */
    default void setQueryTimeoutMillis(long millis) {
        // a statement without a budget of its own has nothing to set
    }

    /**
     * Issues a cancel request on this statement.
     *
     * Once the thread running the statement detects the cancel request, execution
     * will throw an exception. See BasicQueryTest.testCancel for an example of
     * usage of this method.
     *
     * @throws java.sql.SQLException on error
     */
    void cancel() throws SQLException;

    /**
     * Returns execution context if currently executing, null otherwise.
     *
     * @return Execution context
     */
    Execution getCurrentExecution();

    /**
     * Ends the current execution.
     *
     * @param execution Execution; must match the execution that was started
     *
     * @throws IllegalArgumentException if not started, or if execution does not
     *                                  match
     */
    void end(Execution execution);

    /**
     * Lets go of the execution a newer execute of this statement takes the place of: the statement no longer
     * runs it, the execution runs on and ends at its own {@link #end(Execution)} -- every execution gives its
     * own result.
     *
     * @param execution the execution this statement runs
     * @throws IllegalArgumentException if this statement does not run {@code execution}
     */
    void displace(Execution execution);

    /**
     * Starts an execution.
     *
     * @param execution Execution context
     */
    void start(Execution execution);

    /**
     * Returns the ID of this statement, unique within the JVM.
     *
     * @return Unique ID of this statement
     */
    long getId();
}
