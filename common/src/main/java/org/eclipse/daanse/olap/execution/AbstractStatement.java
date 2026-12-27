 /*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (c) 2002-2017 Hitachi Vantara..  All rights reserved.
 *
 * ---- All changes after Fork in 2023 ------------------------
 * 
 * Project: Eclipse daanse
 * 
 * Copyright (c) 2023 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors after Fork in 2023:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */

package org.eclipse.daanse.olap.execution;

import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicLong;

import org.eclipse.daanse.olap.api.calc.profile.ProfileHandler;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.component.Query;

/**
 * Implementation of {@link Statement}.
 *
 * Not part of Mondrian's public API. This class may change without
 * notice.
 *
 * @author jhyde
 */
public abstract class AbstractStatement implements Statement {
    private static final AtomicLong SEQ = new AtomicLong();

    /**
     * Writer to which to send profiling information, or null if profiling is
     * disabled.
     */
    private ProfileHandler profileHandler;

    protected Query query;

    /**
     * Query timeout, in milliseconds. Starts as the one of the context and may be replaced by a
     * caller that has a budget for one statement, which is what a client asking over the wire has.
     */
    private long queryTimeout;

    /**
     * Whether a caller asked for the time above, rather than this statement inheriting the one its
     * context is configured with. Only what a caller asked for outranks the limit the context puts on
     * an execution; the inherited value is the old, unused default and must not start capping queries.
     */
    private boolean timeoutAsked;

    /**
     * The current execution context, or null if query is not executing.
     */
    private Execution execution;

    /**
     * Whether {@link #cancel()} was called before the statement was started.
     * When the statement is started, it will immediately be marked canceled.
     */
    private boolean cancelBeforeStart;

    private final long id;

    /**
     * Creates a StatementImpl.
     */
    protected AbstractStatement(int queryTimeout) {
        this.queryTimeout = queryTimeout * 1000l;
        this.id = SEQ.getAndIncrement();
    }

    @Override
	public synchronized void start(Execution execution) {
        // a statement runs one execution at a time, and only its own; refused with a message rather than an
        // assertion that is silent without -ea
        if (this.execution != null) {
            throw new IllegalStateException("statement " + id + " is already running " + this.execution
                    + "; end it before starting " + execution);
        }
        if (execution.getDaanseStatement() != this) {
            throw new IllegalStateException(execution + " belongs to another statement than " + id);
        }
        this.execution = execution;
        execution.start();
        if (cancelBeforeStart) {
            execution.cancel();
            cancelBeforeStart = false;
        }
    }

    @Override
	public synchronized void cancel() throws SQLException {
        if (execution == null) {
            // There is no current execution. Flag that we need to cancel as
            // soon as we start execution.
            cancelBeforeStart = true;
        } else {
            execution.cancel();
        }
    }

    @Override
	public synchronized void end(Execution execution) {
        // an execution of this statement that a newer execute displaced comes to its own end here: the statement runs
        // another one or none, the execution ends itself and returns its own result; a foreign or never started
        // execution still throws
        if (execution != null && execution != this.execution && execution.getDaanseStatement() == this
                && execution instanceof ExecutionImpl displaced && displaced.hasStarted()) {
            displaced.end();
            return;
        }
        if (execution == null
            || execution != this.execution)
        {
            throw new IllegalArgumentException(
                new StringBuilder().append(execution).append(" != ").append(this.execution).toString());
        }
        this.execution = null;
        execution.end();
    }

    @Override
    public synchronized void displace(Execution execution) {
        // only the place is freed: ended here, the execution would sweep its segment loads and cancel their SQL while
        // the displaced query still waits on it
        if (execution == null || execution != this.execution) {
            throw new IllegalArgumentException(
                new StringBuilder().append(execution).append(" != ").append(this.execution).toString());
        }
        this.execution = null;
    }

    @Override
	public void enableProfiling(ProfileHandler profileHandler) {
        this.profileHandler = profileHandler;
    }

    @Override
	public ProfileHandler getProfileHandler() {
        if (profileHandler != null) {
            return profileHandler;
        }
        // the handler the profiling scopes chose for the running query only; a statement keeps no scope decision
        // past its query
        Query query = getQuery();
        return query == null ? null : query.getProfileHandler();
    }

    @Override
	public long getQueryTimeoutMillis() {
        return queryTimeout;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Takes effect for the queries this statement runs from now on: the budget is read when a
     * query starts, so a caller sets it before executing and not while a query is under way. A
     * negative number is no budget, like zero.
     */
    @Override
    public void setQueryTimeoutMillis(long millis) {
        this.queryTimeout = Math.max(millis, 0L);
        this.timeoutAsked = this.queryTimeout > 0;
    }

    /**
     * Whether a caller gave this statement a time of its own. A statement that only inherited the
     * context's configured value has not been given one, and the context's limit on an execution
     * stands.
     */
    public boolean hasTimeoutOfItsOwn() {
        return timeoutAsked;
    }

    @Override
	public CatalogReader getCatalogReader() {
        return getDaanseConnection().getCatalogReader().withLocus();
    }

    @Override
	public Catalog getCatalog() {
        return getDaanseConnection().getCatalog();
    }


    @Override
	public Query getQuery() {
        return query;
    }

    @Override
	public void setQuery(Query query) {
        this.query = query;
    }

    @Override
	public Execution getCurrentExecution() {
        return execution;
    }

    @Override
	public long getId() {
        return id;
    }
}
