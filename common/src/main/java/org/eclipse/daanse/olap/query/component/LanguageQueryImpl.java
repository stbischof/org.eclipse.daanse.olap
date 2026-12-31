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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.query.component;

import java.io.PrintWriter;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.query.StatementLanguage;
import org.eclipse.daanse.olap.api.query.component.LanguageQuery;
import org.eclipse.daanse.olap.common.AbstractQueryPart;

/**
 * A statement that a {@link StatementLanguage} runs, held as a query component so that every caller of
 * {@code Connection.parseStatement} reaches it without a path of its own.
 */
public class LanguageQueryImpl extends AbstractQueryPart implements LanguageQuery {

    private final StatementLanguage language;
    private final Connection connection;
    private final String text;
    private Map<String, Object> parameters = Map.of();

    public LanguageQueryImpl(StatementLanguage language, Connection connection, String text) {
        this.language = Objects.requireNonNull(language, "language");
        this.connection = Objects.requireNonNull(connection, "connection");
        this.text = Objects.requireNonNull(text, "text");
    }

    @Override
    public StatementLanguage getLanguage() {
        return language;
    }

    @Override
    public String getText() {
        return text;
    }

    @Override
    public Map<String, Object> getParameters() {
        return parameters;
    }

    @Override
    public void setParameters(Map<String, Object> parameters) {
        this.parameters = Map.copyOf(Objects.requireNonNull(parameters, "parameters"));
    }

    @Override
    public List<ResultSet> execute(Map<String, String> properties) throws SQLException {
        return language.execute(connection, text, properties, parameters);
    }

    @Override
    public void unparse(PrintWriter pw) {
        pw.print(text);
    }

    @Override
    public void explain(PrintWriter pw) {
        pw.print(language.getClass().getSimpleName());
        pw.print(": ");
        pw.println(text);
    }
}
