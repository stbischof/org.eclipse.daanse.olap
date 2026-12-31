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

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import java.util.function.Function;
import javax.sql.DataSource;

import org.eclipse.daanse.mdx.model.api.MdxStatement;
import org.eclipse.daanse.mdx.parser.api.MdxParser;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.ContextConfig;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.SessionFormulas;
import org.eclipse.daanse.olap.api.element.db.DatabaseSchema;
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
import org.eclipse.daanse.olap.common.SqlQueryImpl;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.exceptions.FailedToParseQueryException;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.execution.InternalStatement;
import org.eclipse.daanse.olap.guard.GuardDatabaseCatalog;
import org.eclipse.daanse.olap.query.base.ExpressionProviderImpl;
import org.eclipse.daanse.olap.query.base.LanguageRouter;
import org.eclipse.daanse.olap.query.base.QueryProviderImpl;
import org.eclipse.daanse.olap.query.base.StatementRouter;
import org.eclipse.daanse.olap.query.component.DmvQueryImpl;
import org.eclipse.daanse.olap.query.component.LanguageQueryImpl;
import org.eclipse.daanse.olap.query.component.QueryImpl;
import org.eclipse.daanse.sql.guard.api.SqlGuard;
import org.eclipse.daanse.sql.guard.api.SqlGuardFactory;
import org.eclipse.daanse.sql.guard.api.elements.DatabaseCatalog;
import org.eclipse.daanse.sql.guard.api.exception.GuardException;
import org.eclipse.daanse.sql.guard.api.exception.UnparsableStatementGuardException;
import org.slf4j.Logger;
import org.eclipse.daanse.olap.api.relational.RelationalContext;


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

	private String currentSchemaName;
	private String currentDatabaseCatalog;

    protected ConnectionBase() {
//        getContext().getSqlGuardFactory();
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
        // decision-by-exception answered a broken DMV with the SQL guard's complaint and the
        // real parse error was gone.
        if (StatementRouter.asksForALocalCube(queryToParse)) {
            throw new OlapRuntimeException("CREATE GLOBAL CUBE is not supported: this server builds no local (offline)"
                    + " cube for a client to save.");
        }
        StatementRouter.Kind kind = StatementRouter.classify(queryToParse);
        if (kind == StatementRouter.Kind.SQL) {
            return parseSql(statement, queryToParse, funTable, strictValidation);
        }
        if (kind == StatementRouter.Kind.DMV) {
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
     * A statement that reads as SQL goes to the guard first; only if the guard cannot even
     * parse it does the MDX parser get its turn - the classification is lexical and a rare
     * MDX statement can look like SQL, but a SQL error must read as one.
     */
    private QueryComponent parseSql(
        Statement statement,
        String queryToParse,
        FunctionService funTable,
        boolean strictValidation)
    {
        // Only a relational provider can be asked SQL.
        if (!(getContext() instanceof RelationalContext<?> relational)) {
            return parseAsMdxAfterAll(statement, queryToParse, funTable, strictValidation, null);
        }
        Optional<SqlGuardFactory> oSqlGuardFactory = relational.getSqlGuardFactory();
        if (oSqlGuardFactory.isEmpty()) {
            return parseAsMdxAfterAll(statement, queryToParse, funTable, strictValidation, null);
        }
        List<DatabaseSchema> ds = (List<DatabaseSchema>) this.getCatalogReader().getDatabaseSchemas();
        String schemaName = currentSchemaName(relational, ds);
        // the database's catalog, not the OLAP catalog's name: the guard reads a dot in it as a qualifier
        String catalogName = currentDatabaseCatalog;
        DatabaseCatalog dc = new GuardDatabaseCatalog(catalogName, schemaName,
                ds);
        SqlGuard guard = oSqlGuardFactory.get().create(catalogName, schemaName, dc, sqlFunctions(),
                relational.getDialect());
        try {
            String sanetizedSql = guard.guard(queryToParse);
            ContextConfig config = getContext().getConfig();
            return new SqlQueryImpl(sanetizedSql, relational.getDataSource(),
                    sqlTimeout(), config == null ? 0 : config.resultLimit());
        } catch (UnparsableStatementGuardException uex) {
            return parseAsMdxAfterAll(statement, queryToParse, funTable, strictValidation, uex);
        } catch (GuardException guardEx) {
            throw new FailedToParseQueryException(queryToParse, guardEx);
        }
    }

    /** The setting that names the functions a SQL statement may call. */
    public static final String SQL_FUNCTIONS = "sqlGuardFunctions";

    /** The functions a SQL statement may call unless {@value #SQL_FUNCTIONS} names others. */
    public static final String SQL_FUNCTIONS_DEFAULT = "sum,avg,min,max,count,concat";

    /**
     * The functions a SQL statement may call, as the guard's whitelist: the setting
     * {@value #SQL_FUNCTIONS} of the context, a comma separated list of full-match patterns;
     * by default the aggregates and {@code concat}. An empty setting allows no function.
     */
    List<String> sqlFunctions() {
        String configured = getContext().getConfigValue(SQL_FUNCTIONS, SQL_FUNCTIONS_DEFAULT, String.class);
        if (configured == null) {
            configured = SQL_FUNCTIONS_DEFAULT;
        }
        return Arrays.stream(configured.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .toList();
    }

    /** The setting with the seconds a SQL statement may run; it is apart from the query timeout of MDX. */
    public static final String SQL_TIMEOUT = "sqlQueryTimeout";

    /** The seconds a SQL statement may run unless {@value #SQL_TIMEOUT} says otherwise. */
    public static final int SQL_TIMEOUT_DEFAULT = 20;

    /**
     * The seconds a SQL statement may run: the setting {@value #SQL_TIMEOUT} of the context, a whole
     * number or its text, by default {@value #SQL_TIMEOUT_DEFAULT}; 0 means no limit.
     *
     * @throws IllegalArgumentException if the setting is no whole number of seconds or is negative
     */
    int sqlTimeout() {
        Object configured = getContext().getConfigValue(SQL_TIMEOUT, null, Object.class);
        if (configured == null) {
            return SQL_TIMEOUT_DEFAULT;
        }
        long seconds;
        if (configured instanceof Integer || configured instanceof Long || configured instanceof Short) {
            seconds = ((Number) configured).longValue();
        } else if (configured instanceof String text) {
            try {
                seconds = Long.parseLong(text.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(
                        "The setting " + SQL_TIMEOUT + " is no whole number of seconds: " + configured, e);
            }
        } else {
            throw new IllegalArgumentException(
                    "The setting " + SQL_TIMEOUT + " is no whole number of seconds: " + configured);
        }
        if (seconds < 0 || seconds > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "The setting " + SQL_TIMEOUT + " is no whole number of seconds: " + configured);
        }
        return (int) seconds;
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
     * The schema an unqualified table name means: the one the database connection is in
     * ({@code main} on DuckDB, {@code public} on PostgreSQL); an unnamed schema of the
     * catalog stands under this name in the guard's view. When the driver does not say and the
     * catalog has exactly one schema, that one; otherwise the empty string, which resolves
     * nothing and lets the guard report the name as unknown. The database's catalog is read with it
     * ({@code memory} for an in-memory DuckDB), the empty string where the driver does not say.
     */
    private String currentSchemaName(RelationalContext<?> relational, List<DatabaseSchema> schemas) {
        if (currentSchemaName == null) {
            String fromDriver = null;
            String databaseCatalog = null;
            DataSource dataSource = relational.getDataSource();
            if (dataSource != null) {
                try (java.sql.Connection connection = dataSource.getConnection()) {
                    fromDriver = connection.getSchema();
                    databaseCatalog = connection.getCatalog();
                } catch (SQLException e) {
                    getLogger().debug("default schema of catalog {} not readable", getCatalog().getName(), e);
                }
            }
            if (fromDriver == null || fromDriver.isBlank()) {
                fromDriver = schemas.size() == 1 && schemas.get(0).getName() != null ? schemas.get(0).getName() : "";
            }
            currentDatabaseCatalog = databaseCatalog == null ? "" : databaseCatalog;
            currentSchemaName = fromDriver;
        }
        return currentSchemaName;
    }
    
	private QueryComponent parseAsMdxAfterAll(
        Statement statement,
        String queryToParse,
        FunctionService funTable,
        boolean strictValidation,
        Exception sqlFailure)
    {
        try {
            MdxParser parser = getContext().getMdxParserProvider().newParser(queryToParse,
                    funTable.getPropertyWords());
            MdxStatement mdxStatement = parser.parseMdxStatement();
            return getQueryProvider().createQuery(statement, mdxStatement, strictValidation);
        } catch (Exception mdxPE) {
            throw new FailedToParseQueryException(queryToParse,
                    sqlFailure == null ? mdxPE : sqlFailure);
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
