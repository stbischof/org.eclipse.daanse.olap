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
package org.eclipse.daanse.olap.api.query.component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.query.StatementLanguage;

/**
 * A statement in a language the engine does not speak, which a {@link StatementLanguage} runs. The
 * counterpart of {@link SqlQuery} for the guarded SQL path.
 */
public non-sealed interface LanguageQuery extends QueryComponent {

    /** The language that accepted the statement. */
    StatementLanguage getLanguage();

    String getText();

    Map<String, Object> getParameters();

    /** Names without a leading {@code @}; the values are the client's raw ones. */
    void setParameters(Map<String, Object> parameters);

    /**
     * Runs the statement on the connection it was read on, with its parameters.
     *
     * @param properties properties of the caller's request that concern the statement, as a
     *                   {@link StatementLanguage} takes them
     * @return the result sets, one per result table, in order; the caller closes them
     * @throws SQLException if the statement failed
     */
    List<ResultSet> execute(Map<String, String> properties) throws SQLException;
}
