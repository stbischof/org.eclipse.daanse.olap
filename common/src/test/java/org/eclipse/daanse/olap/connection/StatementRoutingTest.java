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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.dmv.model.api.DmvPredicate;
import org.eclipse.daanse.dmv.model.api.DmvStatement;
import org.eclipse.daanse.dmv.parser.api.DmvParser;
import org.eclipse.daanse.dmv.parser.api.DmvParserException;
import org.eclipse.daanse.dmv.parser.api.DmvParserProvider;
import org.eclipse.daanse.mdx.model.api.TransactionKind;
import org.eclipse.daanse.mdx.parser.api.MdxParserProvider;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.query.StatementLanguage;
import org.eclipse.daanse.olap.api.query.component.DmvQuery;
import org.eclipse.daanse.olap.api.query.component.LanguageQuery;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.api.query.component.TransactionCommand;
import org.eclipse.daanse.olap.exceptions.FailedToParseQueryException;
import org.eclipse.daanse.olap.query.base.MdxStatements;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** Which language a text is in is decided before a parser sees it, and the decision steers where it goes. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StatementRoutingTest {

    private static final String DMV = "SELECT * FROM $SYSTEM.DISCOVER_PROPERTIES";
    private static final String SQL = "select * from customer";

    @Mock
    private Context<?> plainContext;
    @Mock
    private Catalog catalog;
    @Mock
    private CatalogReader reader;

    private ProbeConnection over(Context<?> context) {
        when(catalog.getName()).thenReturn("Shop");
        return new ProbeConnection(context, catalog, reader);
    }

    private static DmvParserProvider dmvParserThat(DmvParser parser) {
        return text -> parser;
    }

    private static DmvParserProvider dmvParserThatStumbles(String reason) {
        return text -> {
            throw new DmvParserException(reason);
        };
    }

    private static DmvParser dmvParserHandingOut(DmvStatement statement) {
        return new DmvParser() {
            @Override
            public DmvStatement parseDmvStatement() {
                return statement;
            }

            @Override
            public DmvPredicate parsePredicate() {
                throw new UnsupportedOperationException();
            }
        };
    }

    @Nested
    class WhenALanguageOfTheContextAcceptsTheText {

        @Test
        void theStatementIsThatLanguagesAndNoParserSeesIt() throws Exception {
            StatementLanguage language = mock(StatementLanguage.class);
            when(language.accepts(SQL)).thenReturn(true);
            when(plainContext.getStatementLanguages()).thenReturn(List.of(language));
            ProbeConnection connection = over(plainContext);

            QueryComponent component = connection.read(SQL);

            assertThat(component).isInstanceOf(LanguageQuery.class);
            ((LanguageQuery) component).execute(Map.of("Cube", "Sales"));
            verify(language).execute(connection, SQL, Map.of("Cube", "Sales"), Map.of());
        }
    }

    @Nested
    class WhenTheTextAsksASystemTable {

        @Test
        void aConnectionWithoutADmvParserSaysThatNoneIsInstalled() {
            when(plainContext.getDmvParserProvider()).thenReturn(Optional.empty());

            assertThatThrownBy(() -> over(plainContext).read(DMV))
                    .isInstanceOf(FailedToParseQueryException.class)
                    .hasMessageContaining("no DMV parser is installed");
        }

        @Test
        void aDmvParserThatStumblesIsReportedWithItsOwnReason() {
            when(plainContext.getDmvParserProvider())
                    .thenReturn(Optional.of(dmvParserThatStumbles("no such system table")));

            assertThatThrownBy(() -> over(plainContext).read(DMV))
                    .isInstanceOf(FailedToParseQueryException.class)
                    .hasMessageContaining("no such system table");
        }

        @Test
        void aDmvParserThatReadsTheTextGivesADmvQuery() {
            DmvStatement statement = mock(DmvStatement.class);
            when(plainContext.getDmvParserProvider())
                    .thenReturn(Optional.of(dmvParserThat(dmvParserHandingOut(statement))));

            QueryComponent component = over(plainContext).read(DMV);

            assertThat(component).isInstanceOf(DmvQuery.class);
            assertThat(((DmvQuery) component).statement()).isSameAs(statement);
        }
    }

    @Nested
    class WhenNoLanguageAcceptsAText {

        @Test
        void itIsReadAsMdx() {
            MdxParserProvider parser = ProbeConnection
                    .parserHandingOut(new MdxStatements.Transaction(TransactionKind.BEGIN));
            when(plainContext.getMdxParserProvider()).thenReturn(parser);

            assertThat(over(plainContext).read(SQL)).isInstanceOf(TransactionCommand.class);
        }
    }
}
