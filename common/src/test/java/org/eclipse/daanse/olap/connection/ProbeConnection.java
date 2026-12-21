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
package org.eclipse.daanse.olap.connection;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.util.Locale;

import org.eclipse.daanse.mdx.model.api.MdxStatement;
import org.eclipse.daanse.mdx.parser.api.MdxParser;
import org.eclipse.daanse.mdx.parser.api.MdxParserProvider;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.api.result.Scenario;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The least connection that can read a statement, for tests of the way in, for example
 * {@code new ProbeConnection(context, catalog, reader).read("BEGIN TRANSACTION")}.
 */
public class ProbeConnection extends ConnectionBase {

    private static final FunctionService FUNCTIONS = mock(FunctionService.class);

    private final Context<?> context;
    private final Catalog catalog;
    private final CatalogReader reader;

    public ProbeConnection(Context<?> context, Catalog catalog, CatalogReader reader) {
        this.context = context;
        this.catalog = catalog;
        this.reader = reader;
    }

    /** A parser provider whose parser hands out this statement, whatever the text says. */
    public static MdxParserProvider parserHandingOut(MdxStatement statement) {
        try {
            MdxParser parser = mock(MdxParser.class);
            when(parser.parseMdxStatement()).thenReturn(statement);
            return (text, words) -> parser;
        } catch (Exception neverThrownByAMock) {
            throw new IllegalStateException(neverThrownByAMock);
        }
    }

    /** The text the connection read, parsed and converted. */
    public QueryComponent read(String statement) {
        return parseStatement(null, statement, FUNCTIONS, false);
    }

    @Override
    protected Logger getLogger() {
        return LoggerFactory.getLogger(ProbeConnection.class);
    }

    @Override
    public Context<?> getContext() {
        return context;
    }

    @Override
    public Catalog getCatalog() {
        return catalog;
    }

    @Override
    public CatalogReader getCatalogReader() {
        return reader;
    }

    @Override
    public void close() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Result execute(Query query) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Result execute(Execution execution) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Statement createStatement() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Locale getLocale() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Expression parseExpression(String expression) {
        throw new UnsupportedOperationException();
    }

    @Override
    public QueryComponent parseStatement(String statement) {
        return read(statement);
    }

    @Override
    public void setRole(Role role) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Role getRole() {
        throw new UnsupportedOperationException();
    }

    @Override
    public CacheControl getCacheControl(PrintWriter writer) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Scenario getScenario() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Scenario createScenario() {
        throw new UnsupportedOperationException();
    }

    @Override
    public void setScenario(Scenario scenario) {
        throw new UnsupportedOperationException();
    }

    @Override
    public long getId() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Statement getInternalStatement() {
        throw new UnsupportedOperationException();
    }
}
