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
package org.eclipse.daanse.olap.query.base;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.ResultSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.query.StatementLanguage;
import org.junit.jupiter.api.Test;

/** Which language is asked when a statement is in none of the languages the engine parses itself. */
class LanguageRouterTest {

    private static final StatementLanguage DAX = accepting("EVALUATE");
    private static final StatementLanguage OTHER = accepting("EVALUATE");
    private static final StatementLanguage SPARQL = accepting("SELECT ?");

    @Test
    void noLanguageIsAskedWhenNoneAcceptsTheStatement() {
        assertThat(LanguageRouter.select(List.of(DAX, SPARQL), "SELECT {[Measures].[Amount]} ON 0 FROM [C]"))
                .isEmpty();
    }

    @Test
    void theLanguageThatAcceptsTheStatementIsAsked() {
        assertThat(LanguageRouter.select(List.of(SPARQL, DAX), "EVALUATE ROW(\"x\", 1)")).contains(DAX);
    }

    @Test
    void whereTwoSpeakTheSameLanguageTheFirstOfTheListWins() {
        assertThat(LanguageRouter.select(List.of(OTHER, DAX), "EVALUATE ROW(\"x\", 1)")).contains(OTHER);
        assertThat(LanguageRouter.select(List.of(DAX, OTHER), "EVALUATE ROW(\"x\", 1)")).contains(DAX);
    }

    @Test
    void nothingToAskIsNoFault() {
        assertThat(LanguageRouter.select(List.of(), "EVALUATE ROW(\"x\", 1)")).isEmpty();
        assertThat(LanguageRouter.select(null, "EVALUATE ROW(\"x\", 1)")).isEmpty();
        assertThat(LanguageRouter.select(List.of(DAX), null)).isEmpty();
    }

    private static StatementLanguage accepting(String prefix) {
        return new StatementLanguage() {
            @Override
            public boolean accepts(String statement) {
                return statement.stripLeading().toUpperCase(Locale.ROOT).startsWith(prefix);
            }

            @Override
            public List<ResultSet> execute(Connection connection, String statement, Map<String, String> properties) {
                throw new UnsupportedOperationException("this language is only asked whether it accepts a statement");
            }
        };
    }
}
