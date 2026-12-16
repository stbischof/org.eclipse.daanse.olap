/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.provider.core;
import org.eclipse.daanse.olap.result.NonEmptyResult;
import org.eclipse.daanse.olap.runtime.MemberBudget;
import org.eclipse.daanse.olap.runtime.RuntimeCatalogReader;
import org.eclipse.daanse.olap.runtime.RuntimeCube;
import org.eclipse.daanse.olap.runtime.RuntimeHierarchy;
import org.eclipse.daanse.olap.runtime.RuntimeResult;
import org.eclipse.daanse.olap.util.MemoryWatch;

import java.io.PrintWriter;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.eclipse.daanse.mdx.parser.api.MdxParser;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryAxis;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.api.result.Scenario;
import org.eclipse.daanse.olap.cache.CachePolicy;
import org.eclipse.daanse.olap.connection.ConnectionBase;
import org.eclipse.daanse.olap.exceptions.FailedToParseQueryException;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.execution.ReentrantInternalStatement;
import org.eclipse.daanse.olap.execution.StatementImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A connection to a catalog this provider holds; parsing, validating, compiling and evaluating are the
 * engine's own machinery in {@code common}.
 */
public class ProviderConnection extends ConnectionBase {

    private static final Logger LOGGER = LoggerFactory.getLogger(ProviderConnection.class);

    private final ProviderContext context;
    private static final AtomicLong IDS =
            new AtomicLong();

    private final long id = IDS.incrementAndGet();
    private final Locale locale;
    private Role role;
    private Statement internalStatement;

    ProviderConnection(ProviderContext context) {
        this(context, null);
    }

    /** The locale formats the cells of this connection; {@code null} takes the locale of the machine. */
    ProviderConnection(ProviderContext context, Locale locale) {
        this.context = context;
        this.locale = locale == null ? Locale.getDefault() : locale;
        this.role = context.getCatalog().getDefaultRole();
    }

    @Override
    protected Logger getLogger() {
        return LOGGER;
    }

    @Override
    public Context<?> getContext() {
        return context;
    }

    @Override
    public Catalog getCatalog() {
        return context.getCatalog();
    }

    @Override
    public CatalogReader getCatalogReader() {
        // through the role of this connection, not the default role of the catalog
        return new RuntimeCatalogReader(context.getCatalog(), role, context);
    }

    @Override
    public Role getRole() {
        return role;
    }

    @Override
    public void setRole(Role role) {
        this.role = role;
    }

    @Override
    public Locale getLocale() {
        return locale;
    }

    @Override
    public long getId() {
        return id;
    }

    @Override
    public Statement createStatement() {
        StatementImpl statement = new StatementImpl(this);
        // registered with the context, which announces its start; its close announces the end, so a
        // listener sees the pair
        context.addStatement(statement);
        return statement;
    }

    @Override
    public QueryComponent parseStatement(String mdx) {
        return parseStatement(createStatement(), mdx, context.getFunctionService(), false);
    }


    @Override
    public void close() {
        // The context holds every connection it handed out until it is told otherwise: closing tells it,
        // once, and the context announces the end. A context
        // that has ended has nobody left to tell.
        if (closed.compareAndSet(false, true)) {
            try {
                context.removeConnection(this);
            } catch (OlapRuntimeException ended) {
                // the context has ended already
            }
        }
    }

    private final AtomicBoolean closed = new AtomicBoolean();

    /** The stand this connection reads under, when one was set. */
    private Scenario scenario;

    /**
     * {@inheritDoc}
     *
     * <p>A new stand is published on every cube that has one, so that a query can be read under it. It is
     * not set on this connection by that alone: the caller decides when to read under it.
     */
    @Override
    public Scenario createScenario() {
        if (context.writebackSink() == null) {
            throw new UnsupportedOperationException(
                    "This context has nowhere to put a written value, so there is nothing to try out");
        }
        // The first stand brings the hierarchy it needs with it. A catalog nobody writes to keeps the
        // metadata it was built with - a dimension nobody asked for would show up in every answer about it.
        context.getCatalog().standsForTryingValuesOut();
        ProviderScenario made = new ProviderScenario(context);
        made.register(context.getCatalog());
        return made;
    }

    @Override
    public Result execute(
            Query query) {
        // a query timeout of 0 means no limit, not a time of length zero that ends the query at once
        long timeoutMillis = query.getStatement().getQueryTimeoutMillis();
        return execute(new ExecutionImpl(query.getStatement(),
                timeoutMillis <= 0 ? Optional.empty()
                        : Optional.of(Duration.ofMillis(timeoutMillis))));
    }

    /**
     * Runs a query and materialises its result, inside the scope of the execution: functions
     * look the current execution up for the deadline and for cancellation. A NON EMPTY axis is
     * filtered after the evaluation, as for every provider.
     */
    @Override
    public Result execute(
            Execution execution) {
        Statement statement = execution.getDaanseStatement();
        boolean[] started = { false };
        // the heap is watched when memoryMonitor is on
        try (MemoryWatch watch = MemoryWatch
                .during(context, execution, String.valueOf(statement.getQuery()))) {
            return ExecutionContext.where(execution.asContext(), () -> {
                // a statement runs one execution at a time: one still running from an earlier execute is ended first;
                // start itself still refuses a second one
                synchronized (statement) {
                    Execution previous = statement.getCurrentExecution();
                    if (previous != null && previous != execution) {
                        statement.end(previous);
                    }
                }
                statement.start(execution);
                started[0] = true;
                Result res = new RuntimeResult(execution, true);
                int i = 0;
                for (QueryAxis axis : statement.getQuery().getAxes()) {
                    if (axis.isNonEmpty()) {
                        res = new NonEmptyResult(res, execution, i);
                    }
                    ++i;
                }
                return res;
            });
        } finally {
            // ended also when the evaluation fails: a second execute of the same statement then reports the
            // same error instead of tripping over an execution still running
            // only the execution still current is ended here: a second execute of the same statement may have
            // ended this one already and started its own
            if (started[0]) {
                synchronized (statement) {
                    if (statement.getCurrentExecution() == execution) {
                        statement.end(execution);
                    }
                }
            }
            forgetMembersNotToBeKept(statement.getQuery());
            MemberBudget.enforceAfter(statement.getQuery());
        }
    }

    /**
     * A cube whose policy says members are not kept ({@code CachePolicyDef.members == false}, or the {@code
     * daanse:cache.members} tag) reads its members from the source again for every query: the loader forgets
     * them when the query ends. Within one query they stay, so a query sees one consistent set.
     */
    private static void forgetMembersNotToBeKept(Query query) {
        if (query == null || !(query.getCube() instanceof RuntimeCube cube)) {
            return;
        }
        CachePolicy policy = cube.cachePolicy();
        for (Hierarchy hierarchy : cube.getHierarchies()) {
            if (hierarchy instanceof RuntimeHierarchy own && own.loader() != null
                    && !CachePolicy.membersFor(own.getMetaData(), policy)) {
                own.loader().forget();
            }
        }
    }

    @Override
    public CacheControl getCacheControl(PrintWriter trace) {
        return new ProviderCacheControl(context, trace);
    }

    /**
     * The statement the engine uses for its own lookups while it resolves a query. One per connection,
     * created on first use, and of the reentrant kind: several lookups may run on it at once, and nobody
     * closes it but the connection.
     */
    @Override
    public Statement getInternalStatement() {
        if (internalStatement == null) {
            internalStatement = new ReentrantInternalStatement(this);
        }
        return internalStatement;
    }

    @Override
    public Scenario getScenario() {
        return scenario;
    }

    @Override
    public Expression parseExpression(String expression) {
        try {
            MdxParser parser = context.getMdxParserProvider().newParser(expression,
                    context.getFunctionService().getPropertyWords());
            return getExpressionProvider().createExpression(parser.parseExpression());
        } catch (Throwable e) {
            throw new FailedToParseQueryException(expression, e);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Reads from now on go through this stand. Putting it away writes nothing: what a stand holds is made
     * permanent by a commit, not by being forgotten.
     */
    @Override
    public void setScenario(Scenario scenario) {
        this.scenario = scenario;
    }
}
