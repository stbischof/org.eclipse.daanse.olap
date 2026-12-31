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
 */

package org.eclipse.daanse.olap.connection;

import java.util.List;
import java.util.Optional;

import java.util.function.Function;

import org.eclipse.daanse.mdx.model.api.MdxStatement;
import org.eclipse.daanse.mdx.parser.api.MdxParser;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.SessionFormulas;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.api.query.ExpressionProvider;
import org.eclipse.daanse.olap.api.query.QueryProvider;
import org.eclipse.daanse.olap.api.query.StatementLanguage;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.dmv.parser.api.DmvParserProvider;
import org.eclipse.daanse.olap.common.ExecuteDurationUtil;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.exceptions.FailedToParseQueryException;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.execution.InternalStatement;
import org.eclipse.daanse.olap.query.base.ExpressionProviderImpl;
import org.eclipse.daanse.olap.query.base.LanguageRouter;
import org.eclipse.daanse.olap.query.base.QueryProviderImpl;
import org.eclipse.daanse.olap.query.base.StatementRouter;
import org.eclipse.daanse.olap.query.component.DmvQueryImpl;
import org.eclipse.daanse.olap.query.component.LanguageQueryImpl;
import org.eclipse.daanse.olap.query.component.QueryImpl;
import org.slf4j.Logger;


/**
 * ConnectionBase implements some of the methods in
 * {@link Connection}.
 *
 * @author jhyde
 * @since 6 August, 2001
 */
public abstract class ConnectionBase implements Connection {

    QueryProvider queryProvider = new QueryProviderImpl();

    /** The session formulas this connection reads; its own until a server hands it its session's. */
    private volatile SessionFormulas sessionFormulas;

    @Override
    public SessionFormulas getSessionFormulas() {
        SessionFormulas formulas = sessionFormulas;
        if (formulas == null) {
            synchronized (this) {
                if (sessionFormulas == null) {
                    sessionFormulas = new SessionFormulaStore();
                }
                formulas = sessionFormulas;
            }
        }
        return formulas;
    }

    @Override
    public void setSessionFormulas(SessionFormulas formulas) {
        this.sessionFormulas = formulas;
    }

    ExpressionProvider expressionProvider = new ExpressionProviderImpl();

    protected ConnectionBase() {
    }

    protected abstract Logger getLogger();


    @Override
	public Query parseQuery(String query) {
        return (Query) parseStatement(query);
    }

    /**
     * Parses a query, with specified function table and the mode for strict
     * validation(if true then invalid members are not ignored).
     *
     * This method is only used in testing and by clients that need to
     * support customized parser behavior. That is why this method is not part
     * of the Connection interface.
     *
     * 
     *
     * @param statement Evaluation context
     * @param queryToParse MDX query that requires special parsing
     * @param funTable Customized function table to use in parsing
     * @param strictValidation If true, do not ignore invalid members
     * @return Query the corresponding Query object if parsing is successful
     * @throws OlapRuntimeException if parsing fails
     */
    public QueryComponent parseStatement(
        Statement statement,
        String queryToParse,
        FunctionService funTable,
        boolean strictValidation)
    {
        if (getLogger().isDebugEnabled()) {
            String s = new StringBuilder().append(Util.NL).append(queryToParse.replaceAll("[\n\r]", "_")).toString();
            getLogger().debug(s);
        }

        // A language the engine does not speak is asked first: the router below calls anything unknown MDX, so
        // such a statement would fail in the MDX parser with a message about the wrong thing.
        Optional<StatementLanguage> language =
                LanguageRouter.select(getContext().getStatementLanguages(), queryToParse);
        if (language.isPresent()) {
            return new LanguageQueryImpl(language.get(), this, queryToParse);
        }

        // The kind is decided before any parser runs, not by which parser happens to fail:
        // decision-by-exception answers a broken DMV with another parser's complaint and loses
        // the real parse error.
        if (StatementRouter.asksForALocalCube(queryToParse)) {
            throw new OlapRuntimeException("CREATE GLOBAL CUBE is not supported: this server builds no local (offline)"
                    + " cube for a client to save.");
        }
        if (StatementRouter.classify(queryToParse) == StatementRouter.Kind.DMV) {
            return parseDmv(queryToParse);
        }

        MdxStatement mdxStatement;
        try {
            MdxParser parser = getContext().getMdxParserProvider().newParser(queryToParse,
                    funTable.getPropertyWords());
            mdxStatement = parser.parseMdxStatement();
        } catch (Exception mdxPE) {
            throw new FailedToParseQueryException(queryToParse, mdxPE);
        }
        // Conversion runs outside the catch: a conversion error is not a parse error and
        // carries its own message.
        return getQueryProvider().createQuery(statement, mdxStatement, strictValidation);
    }

    /**
     * A statement's text parsed as both arts parse it: in an internal statement of its own, under an
     * execution of it, so that what the parse does -- the names it looks up, the members it reads -- runs in
     * an execution context and an observer finds it under the request. Being internal, the statement stands
     * for no query of its own: it makes no span. A query keeps it; anything else, and a parse that fails,
     * closes it at once.
     *
     * @param parse the parse in the statement given: the art's own commands first, else
     *              {@link #parseStatement(Statement, String, FunctionService, boolean)}
     */
    protected QueryComponent parseInAnInternalStatement(String text,
            Function<Statement, QueryComponent> parse) {
        Statement statement = new InternalStatement(this);
        getContext().addStatement(statement);
        ExecutionImpl execution = new ExecutionImpl(
                statement, ExecuteDurationUtil.executeDurationValue(getContext()));
        QueryComponent parsed;
        try {
            parsed = ExecutionContext.where(execution.asContext(),
                    () -> parse.apply(statement));
        } catch (RuntimeException | Error failed) {
            statement.close();
            throw failed;
        }
        if (parsed instanceof QueryImpl query) {
            query.setOwnStatement(true);
        } else {
            statement.close();
        }
        return parsed;
    }

    /**
     * Closes the statements of this connection that are still open, as a JDBC connection does when it closes. Parsing
     * a query makes a statement of its own, registered with the context so that a cancel finds it, and nobody closed
     * it: every request of the XMLA server -- a connection, a parse, a close -- left one behind in the context, with
     * its query, for as long as the server ran.
     */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    protected void closeStatements() {
        List<Statement> open;
        try {
            open = List.copyOf(((Context) getContext()).getStatements(this));
        } catch (OlapRuntimeException ended) {
            return; // the context has ended already
        }
        for (Statement statement : open) {
            try {
                statement.close();
            } catch (OlapRuntimeException ended) {
                return; // the context ended meanwhile
            }
        }
    }

    /**
     * A DMV is its own language with its own parser service. No parser installed means the
     * query is refused with that reason - not handed to parsers that would guess wrong.
     */
    private QueryComponent parseDmv(String queryToParse) {
        Optional<DmvParserProvider> provider = getContext().getDmvParserProvider();
        if (provider.isEmpty()) {
            throw new FailedToParseQueryException(queryToParse,
                    new IllegalStateException("no DMV parser is installed"));
        }
        try {
            return new DmvQueryImpl(provider.get().newParser(queryToParse).parseDmvStatement());
        } catch (Exception dmvPE) {
            throw new FailedToParseQueryException(queryToParse, dmvPE);
        }
    }

    public QueryProvider getQueryProvider() {
        return queryProvider;
    }

    public ExpressionProvider getExpressionProvider() {
        return expressionProvider;
    }

}
