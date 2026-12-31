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
package org.eclipse.daanse.olap.connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.sql.Connection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import javax.sql.DataSource;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.relational.RelationalContext;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.db.DatabaseSchema;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryComponent;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.api.result.Scenario;
import org.eclipse.daanse.olap.element.db.DatabaseColumnImpl;
import org.eclipse.daanse.olap.element.db.DatabaseSchemaImpl;
import org.eclipse.daanse.olap.element.db.DatabaseTableImpl;
import org.eclipse.daanse.sql.guard.api.SqlGuard;
import org.eclipse.daanse.sql.guard.api.SqlGuardFactory;
import org.eclipse.daanse.sql.guard.api.elements.DatabaseCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConnectionBaseParseSqlTest {

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private RelationalContext<?> context;
    @Mock
    private Catalog catalog;
    @Mock
    private CatalogReader reader;
    @Mock
    private DatabaseSchema mainSchema;
    @Mock
    private SqlGuardFactory guardFactory;
    @Mock
    private SqlGuard guard;
    @Mock
    private DataSource dataSource;
    @Mock
    private Connection jdbc;

    /** The least ConnectionBase that can run parseStatement. */
    private final class TestConnection extends ConnectionBase {
        @Override protected Logger getLogger() { return LoggerFactory.getLogger(TestConnection.class); }
        @Override public Context<?> getContext() { return context; }
        @Override public Catalog getCatalog() { return catalog; }
        @Override public CatalogReader getCatalogReader() { return reader; }
        // every other Connection method: throw UnsupportedOperationException

        @Override
        public void close() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Result execute(Query query) {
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
		public Expression parseExpression(String s) {
            throw new UnsupportedOperationException();
		}
		@Override
		public QueryComponent parseStatement(String mdx) {
            throw new UnsupportedOperationException();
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
		public CacheControl getCacheControl(PrintWriter pw) {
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
		@Override
		public Result execute(Execution execution) {
            throw new UnsupportedOperationException();
		}
    }

    @Test
    void theGuardIsToldTheDatabasesCatalogAndTheConnectionsDefaultSchema() throws Exception {
        when(catalog.getName()).thenReturn("FoodMart");
        when(mainSchema.getName()).thenReturn("main");
        when(reader.getDatabaseSchemas()).thenAnswer(i -> List.of(mainSchema));
        when(context.getSqlGuardFactory()).thenReturn(Optional.of(guardFactory));
        when(context.getStatementLanguages()).thenReturn(List.of());
        when(context.getDataSource()).thenReturn(dataSource);
        when(dataSource.getConnection()).thenReturn(jdbc);
        when(jdbc.getCatalog()).thenReturn("foodmart");
        when(jdbc.getSchema()).thenReturn("main");
        when(guardFactory.create(anyString(), anyString(), any(), anyList(), any())).thenReturn(guard);
        when(guard.guard("select * from customer")).thenReturn("SELECT \"customer\".\"id\" FROM \"main\".\"customer\"");

        QueryComponent query = new TestConnection().parseStatement(null, "select * from customer",
                mock(FunctionService.class), false);

        ArgumentCaptor<String> catalogName = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> schemaName = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<DatabaseCatalog> guarded = ArgumentCaptor.forClass(DatabaseCatalog.class);
        verify(guardFactory).create(catalogName.capture(), schemaName.capture(), guarded.capture(), anyList(), any());
        assertThat(catalogName.getValue()).isEqualTo("foodmart");
        assertThat(schemaName.getValue()).isEqualTo("main");
        assertThat(guarded.getValue().getName()).isEqualTo("foodmart");
        assertThat(query).isNotNull();
    }

    /**
     * {@code SELECT COUNT(*) FROM customer} on a catalog whose one schema has no name: the guard resolves an
     * unqualified table in the schema it is told is current, so the table must stand under that schema in its view.
     */
    @Test
    void aTableOfAnUnnamedSchemaStandsInTheSchemaTheConnectionIsIn() throws Exception {
        DatabaseColumnImpl id = new DatabaseColumnImpl();
        id.setName("id");
        DatabaseTableImpl customer = new DatabaseTableImpl();
        customer.setName("customer");
        customer.setDbColumns(List.of(id));
        DatabaseSchemaImpl unnamed = new DatabaseSchemaImpl();
        unnamed.setDbTables(List.of(customer));
        when(catalog.getName()).thenReturn("FoodMart");
        when(reader.getDatabaseSchemas()).thenAnswer(i -> List.of(unnamed));
        when(context.getSqlGuardFactory()).thenReturn(Optional.of(guardFactory));
        when(context.getStatementLanguages()).thenReturn(List.of());
        when(context.getDataSource()).thenReturn(dataSource);
        when(dataSource.getConnection()).thenReturn(jdbc);
        when(jdbc.getSchema()).thenReturn("main");
        when(guardFactory.create(anyString(), anyString(), any(), anyList(), any())).thenReturn(guard);
        when(guard.guard(anyString())).thenReturn("SELECT COUNT(*) FROM \"main\".\"customer\"");

        new TestConnection().parseStatement(null, "SELECT COUNT(*) FROM customer", mock(FunctionService.class), false);

        ArgumentCaptor<DatabaseCatalog> guarded = ArgumentCaptor.forClass(DatabaseCatalog.class);
        verify(guardFactory).create(eq(""), eq("main"), guarded.capture(), anyList(), any());
        assertThat(guarded.getValue().getDatabaseSchemas()).as("the unnamed schema stands as the connection's")
                .extracting("name").containsExactly("main");
        assertThat(guarded.getValue().getDatabaseSchemas().get(0).getDatabaseTables()).as("with its table")
                .extracting("name").containsExactly("customer");
    }

    /**
     * The guard is told the catalog of the database the statement reads, not the name of the OLAP catalog: a name
     * read from a file often has a dot in it, which the guard reads as a qualified name and then finds no table.
     */
    @Test
    void theGuardIsToldTheDatabasesCatalogNotTheOlapCatalogsName() throws Exception {
        when(catalog.getName()).thenReturn("structure.AShopOfTwoCities");
        when(mainSchema.getName()).thenReturn("main");
        when(reader.getDatabaseSchemas()).thenAnswer(i -> List.of(mainSchema));
        when(context.getSqlGuardFactory()).thenReturn(Optional.of(guardFactory));
        when(context.getStatementLanguages()).thenReturn(List.of());
        when(context.getDataSource()).thenReturn(dataSource);
        when(dataSource.getConnection()).thenReturn(jdbc);
        when(jdbc.getCatalog()).thenReturn("memory");
        when(jdbc.getSchema()).thenReturn("main");
        when(guardFactory.create(anyString(), anyString(), any(), anyList(), any())).thenReturn(guard);
        when(guard.guard(anyString())).thenReturn("SELECT 1");

        new TestConnection().parseStatement(null, "select 1 from t", mock(FunctionService.class), false);

        ArgumentCaptor<DatabaseCatalog> guarded = ArgumentCaptor.forClass(DatabaseCatalog.class);
        verify(guardFactory).create(eq("memory"), eq("main"), guarded.capture(), anyList(), any());
        assertThat(guarded.getValue().getName()).as("the guard's view is of the database's catalog")
                .isEqualTo("memory");
    }

    /**
     * Without a database to ask, the guard is told no catalog at all: the OLAP catalog's name, dot and all, is not
     * the database's.
     */
    @Test
    void aDottedOlapCatalogNameNeverReachesTheGuard() throws Exception {
        when(catalog.getName()).thenReturn("structure.AShopOfTwoCities");
        when(mainSchema.getName()).thenReturn("main");
        when(reader.getDatabaseSchemas()).thenAnswer(i -> List.of(mainSchema));
        when(context.getSqlGuardFactory()).thenReturn(Optional.of(guardFactory));
        when(context.getStatementLanguages()).thenReturn(List.of());
        when(context.getDataSource()).thenReturn(null);
        when(guardFactory.create(anyString(), anyString(), any(), anyList(), any())).thenReturn(guard);
        when(guard.guard(anyString())).thenReturn("SELECT 1");

        new TestConnection().parseStatement(null, "select 1 from t", mock(FunctionService.class), false);

        ArgumentCaptor<DatabaseCatalog> guarded = ArgumentCaptor.forClass(DatabaseCatalog.class);
        verify(guardFactory).create(eq(""), eq("main"), guarded.capture(), anyList(), any());
        assertThat(guarded.getValue().getName()).as("no catalog in the guard's view").isEmpty();
    }

    @Test
    void aDriverWithoutSchemasFallsBackToTheSingleSchemaOfTheCatalog() throws Exception {
        when(catalog.getName()).thenReturn("FoodMart");
        when(mainSchema.getName()).thenReturn("public");
        when(reader.getDatabaseSchemas()).thenAnswer(i -> List.of(mainSchema));
        when(context.getSqlGuardFactory()).thenReturn(Optional.of(guardFactory));
        when(context.getStatementLanguages()).thenReturn(List.of());
        when(context.getDataSource()).thenReturn(dataSource);
        when(dataSource.getConnection()).thenReturn(jdbc);
        when(jdbc.getSchema()).thenReturn(null);
        when(guardFactory.create(anyString(), anyString(), any(), anyList(), any())).thenReturn(guard);
        when(guard.guard(anyString())).thenReturn("SELECT 1");

        new TestConnection().parseStatement(null, "select 1 from t", mock(FunctionService.class), false);

        verify(guardFactory).create(eq(""), eq("public"), any(), anyList(), any());
    }

    @Test
    void theDefaultSchemaIsReadOnce() throws Exception {
        when(catalog.getName()).thenReturn("FoodMart");
        when(reader.getDatabaseSchemas()).thenAnswer(i -> List.of(mainSchema));
        when(context.getSqlGuardFactory()).thenReturn(Optional.of(guardFactory));
        when(context.getStatementLanguages()).thenReturn(List.of());
        when(context.getDataSource()).thenReturn(dataSource);
        when(dataSource.getConnection()).thenReturn(jdbc);
        when(jdbc.getSchema()).thenReturn("main");
        when(guardFactory.create(anyString(), anyString(), any(), anyList(), any())).thenReturn(guard);
        when(guard.guard(anyString())).thenReturn("SELECT 1");

        TestConnection connection = new TestConnection();
        connection.parseStatement(null, "select 1 from t", mock(FunctionService.class), false);
        connection.parseStatement(null, "select 2 from t", mock(FunctionService.class), false);

        verify(dataSource).getConnection();
    }

    /** The functions a statement may call come from the context's setting, the aggregates by default. */
    @Test
    void theWhitelistComesFromTheSetting() throws Exception {
        when(catalog.getName()).thenReturn("FoodMart");
        when(reader.getDatabaseSchemas()).thenAnswer(i -> List.of(mainSchema));
        when(context.getSqlGuardFactory()).thenReturn(Optional.of(guardFactory));
        when(context.getStatementLanguages()).thenReturn(List.of());
        when(context.getDataSource()).thenReturn(dataSource);
        when(dataSource.getConnection()).thenReturn(jdbc);
        when(jdbc.getSchema()).thenReturn("main");
        when(guardFactory.create(anyString(), anyString(), any(), anyList(), any())).thenReturn(guard);
        when(guard.guard(anyString())).thenReturn("SELECT 1");

        when(context.getConfigValue(eq(ConnectionBase.SQL_FUNCTIONS), any(), eq(String.class)))
                .thenReturn(ConnectionBase.SQL_FUNCTIONS_DEFAULT);
        new TestConnection().parseStatement(null, "select 1 from t", mock(FunctionService.class), false);
        verify(guardFactory).create(anyString(), anyString(), any(),
                eq(List.of("sum", "avg", "min", "max", "count", "concat")), any());

        when(context.getConfigValue(eq(ConnectionBase.SQL_FUNCTIONS), any(), eq(String.class)))
                .thenReturn(" trim , (?i)upper ,");
        new TestConnection().parseStatement(null, "select 2 from t", mock(FunctionService.class), false);
        verify(guardFactory).create(anyString(), anyString(), any(), eq(List.of("trim", "(?i)upper")), any());
    }

    @Test
    void theSqlTimeoutHasASettingOfItsOwn() {
        assertThat(new TestConnection().sqlTimeout()).isEqualTo(ConnectionBase.SQL_TIMEOUT_DEFAULT);

        when(context.getConfigValue(eq(ConnectionBase.SQL_TIMEOUT), any(), eq(Object.class))).thenReturn(90);
        assertThat(new TestConnection().sqlTimeout()).isEqualTo(90);

        when(context.getConfigValue(eq(ConnectionBase.SQL_TIMEOUT), any(), eq(Object.class))).thenReturn(" 0 ");
        assertThat(new TestConnection().sqlTimeout()).isZero();

        when(context.getConfigValue(eq(ConnectionBase.SQL_TIMEOUT), any(), eq(Object.class))).thenReturn("soon");
        Assertions.assertThatThrownBy(() -> new TestConnection().sqlTimeout())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(ConnectionBase.SQL_TIMEOUT);

        when(context.getConfigValue(eq(ConnectionBase.SQL_TIMEOUT), any(), eq(Object.class))).thenReturn(-5);
        Assertions.assertThatThrownBy(() -> new TestConnection().sqlTimeout())
                .isInstanceOf(IllegalArgumentException.class);
    }
}
