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

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.sql.DataSource;

import org.assertj.core.api.Assertions;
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
import org.eclipse.daanse.olap.api.query.component.SqlQuery;
import org.eclipse.daanse.olap.api.query.component.TransactionCommand;
import org.eclipse.daanse.olap.api.relational.RelationalContext;
import org.eclipse.daanse.olap.exceptions.FailedToParseQueryException;
import org.eclipse.daanse.olap.query.base.MdxStatements;
import org.eclipse.daanse.olap.query.base.StatementRouter;
import org.eclipse.daanse.sql.guard.api.SqlGuard;
import org.eclipse.daanse.sql.guard.api.SqlGuardFactory;
import org.eclipse.daanse.sql.guard.api.exception.UnallowedStatementTypeGuardException;
import org.eclipse.daanse.sql.guard.api.exception.UnparsableStatementGuardException;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.Mockito;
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
    private RelationalContext<?> relationalContext;
    @Mock
    private Catalog catalog;
    @Mock
    private CatalogReader reader;

    private ProbeConnection over(Context<?> context) {
        when(catalog.getName()).thenReturn("Shop");
        when(reader.getDatabaseSchemas()).thenAnswer(call -> List.of());
        return new ProbeConnection(context, catalog, reader);
    }

    private static SqlGuardFactory guardThat(SqlGuard guard) {
        return (catalogName, schemaName, databaseCatalog, functions, dialect) -> guard;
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
    class WhenTheTextReadsAsSql {

        @Test
        void aContextWithoutARelationalSideReadsItAsMdxInstead() {
            MdxParserProvider parser = ProbeConnection
                    .parserHandingOut(new MdxStatements.Transaction(TransactionKind.BEGIN));
            when(plainContext.getMdxParserProvider()).thenReturn(parser);

            assertThat(over(plainContext).read(SQL)).isInstanceOf(TransactionCommand.class);
        }

        @Test
        void aGuardedStatementBecomesTheSqlTheGuardGaveBack() {
            when(relationalContext.getSqlGuardFactory())
                    .thenReturn(Optional.of(guardThat(sql -> "SELECT \"id\" FROM \"customer\"")));

            QueryComponent component = over(relationalContext).read(SQL);

            assertThat(component).isInstanceOf(SqlQuery.class);
            assertThat(((SqlQuery) component).getSql()).isEqualTo("SELECT \"id\" FROM \"customer\"");
        }

        @Test
        void aStatementTheGuardTurnsDownIsReportedAsAFailureToParse() {
            when(relationalContext.getSqlGuardFactory()).thenReturn(Optional.of(guardThat(sql -> {
                throw new UnallowedStatementTypeGuardException("DELETE is not allowed");
            })));

            assertThatThrownBy(() -> over(relationalContext).read(SQL))
                    .isInstanceOf(FailedToParseQueryException.class)
                    .hasMessageContaining("DELETE is not allowed");
        }

        @Test
        void aStatementTheGuardCannotReadIsTriedAsMdxAndKeepsTheSqlReasonWhenThatFailsToo() {
            UnparsableStatementGuardException sqlFailure = new UnparsableStatementGuardException();
            when(relationalContext.getSqlGuardFactory()).thenReturn(Optional.of(guardThat(sql -> {
                throw sqlFailure;
            })));
            when(relationalContext.getMdxParserProvider()).thenReturn((text, words) -> {
                throw new IllegalStateException("the MDX parser did not like it either");
            });

            assertThatThrownBy(() -> over(relationalContext).read(SQL))
                    .isInstanceOf(FailedToParseQueryException.class)
                    .hasCause(sqlFailure);
        }
    }

    @Nested
    class WhenAnMdxSelectNamesItsAxisByNumberAndItsCubeWithoutBrackets {

        @Test
        @Disabled("Expected: SELECT ... ON 0 FROM C is MDX, because ON 0 names an axis and no SQL statement"
                + " does. Today the router looks for the lower-case texts \"on 0\" and \"on 1\" in a text it"
                + " has already upper-cased, so neither can ever match and the statement is taken for SQL"
                + " (org.eclipse.daanse.olap.query.base.StatementRouter.classify).")
        void theTextIsTakenForMdx() {
            assertThat(StatementRouter.classify("SELECT {[Measures].[Amount]} ON 0 FROM C"))
                    .isEqualTo(StatementRouter.Kind.MDX);
        }

        @Test
        void anAxisWrittenOutOrABracketedCubeIsTakenForMdxToday() {
            assertThat(StatementRouter.classify("SELECT {[Measures].[Amount]} ON COLUMNS FROM C"))
                    .isEqualTo(StatementRouter.Kind.MDX);
            assertThat(StatementRouter.classify("SELECT {[Measures].[Amount]} ON 0 FROM [C]"))
                    .isEqualTo(StatementRouter.Kind.MDX);
        }
    }

    @Nested
    class WhenASqlStatementIsRun {

        @Test
        void theDatabaseConnectionAndTheStatementAreGivenBackWithTheRows() throws Exception {
            DataSource dataSource = mock(DataSource.class);
            Connection database = mock(Connection.class);
            Statement statement = mock(Statement.class);
            // reading the statement looks up the current schema on a connection of its own first
            Connection lookup = mock(Connection.class);
            when(dataSource.getConnection()).thenReturn(lookup, database);
            when(database.createStatement()).thenReturn(statement);
            when(relationalContext.getDataSource()).thenReturn(dataSource);
            when(relationalContext.getSqlGuardFactory()).thenReturn(Optional.of(guardThat(sql -> "SELECT 1")));

            ResultSet rows = mock(ResultSet.class);
            when(statement.executeQuery(ArgumentMatchers.anyString())).thenReturn(rows);

            ResultSet given = ((SqlQuery) over(relationalContext).read(SQL)).execute();
            verify(database, Mockito.never()).close();
            given.close();

            verify(rows).close();
            verify(statement).close();
            verify(database).close();
        }

        @Test
        void aStatementThatFailsGivesTheConnectionBackAtOnce() throws Exception {
            DataSource dataSource = mock(DataSource.class);
            Connection database = mock(Connection.class);
            Statement statement = mock(Statement.class);
            // reading the statement looks up the current schema on a connection of its own first
            Connection lookup = mock(Connection.class);
            when(dataSource.getConnection()).thenReturn(lookup, database);
            when(database.createStatement()).thenReturn(statement);
            when(statement.executeQuery(ArgumentMatchers.anyString()))
                    .thenThrow(new SQLException("no such table"));
            when(relationalContext.getDataSource()).thenReturn(dataSource);
            when(relationalContext.getSqlGuardFactory()).thenReturn(Optional.of(guardThat(sql -> "SELECT 1")));

            Assertions.assertThatThrownBy(() -> ((SqlQuery) over(relationalContext).read(SQL)).execute())
                    .hasMessageContaining("no such table");
            verify(statement).close();
            verify(database).close();
        }
    }
}
