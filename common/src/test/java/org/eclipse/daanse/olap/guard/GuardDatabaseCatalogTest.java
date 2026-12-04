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
package org.eclipse.daanse.olap.guard;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.api.element.db.DatabaseColumn;
import org.eclipse.daanse.olap.api.element.db.DatabaseSchema;
import org.eclipse.daanse.olap.api.element.db.DatabaseTable;
import org.eclipse.daanse.olap.element.db.DatabaseColumnImpl;
import org.eclipse.daanse.olap.element.db.DatabaseSchemaImpl;
import org.eclipse.daanse.olap.element.db.DatabaseTableImpl;
import org.junit.jupiter.api.Test;

/**
 * The catalog's schema reaches the SQL guard whole and with its names; a missing list is empty, a schema without
 * a name is the unnamed schema ''.
 */
class GuardDatabaseCatalogTest {

    static DatabaseColumn column(String name) {
        DatabaseColumnImpl column = new DatabaseColumnImpl();
        column.setName(name);
        return column;
    }

    static DatabaseTable table(String name, List<DatabaseColumn> columns) {
        DatabaseTableImpl table = new DatabaseTableImpl();
        table.setName(name);
        table.setDbColumns(columns);
        return table;
    }

    static DatabaseSchema schema(String name, List<DatabaseTable> tables) {
        DatabaseSchemaImpl schema = new DatabaseSchemaImpl();
        schema.setName(name);
        schema.setDbTables(tables);
        return schema;
    }

    @Test
    void everyLevelArrivesWithItsNames() {
        GuardDatabaseCatalog catalog = new GuardDatabaseCatalog("Shop", "main", List.of(
                schema("public", List.of(table("sales", List.of(column("id"), column("amount"))))),
                schema(null, List.of(table("stock", List.of(column("id"), column("count")))))));

        assertThat(catalog.getName()).isEqualTo("Shop");
        assertThat(catalog.getDatabaseSchemas()).as("the unnamed schema is the connection's")
                .extracting("name").containsExactly("public", "main");
        assertThat(catalog.getDatabaseSchemas().get(0).getDatabaseTables()).extracting("name").containsExactly("sales");
        assertThat(catalog.getDatabaseSchemas().get(0).getDatabaseTables().get(0).getDatabaseColumns())
                .extracting("name").containsExactly("id", "amount");
        assertThat(catalog.getDatabaseSchemas().get(1).getDatabaseTables().get(0).getDatabaseColumns())
                .extracting("name").containsExactly("id", "count");
    }

    @Test
    void aMissingListOnAnyLevelIsEmpty() {
        assertThat(new GuardDatabaseCatalog("Shop", "main", null).getDatabaseSchemas()).isEmpty();
        assertThat(new GuardDatabaseCatalog("Shop", "main", List.of(schema("s", null))).getDatabaseSchemas().get(0)
                .getDatabaseTables()).isEmpty();
        assertThat(new GuardDatabaseCatalog("Shop", "main", List.of(schema("s", List.of(table("t", null)))))
                .getDatabaseSchemas().get(0).getDatabaseTables().get(0).getDatabaseColumns()).isEmpty();
    }

    /** Without a schema from the connection an unnamed schema stays unnamed, and an empty name counts as none. */
    @Test
    void anUnnamedSchemaWithoutACurrentSchemaStaysUnnamed() {
        assertThat(new GuardDatabaseCatalog("Shop", "", List.of(schema(null, List.of()))).getDatabaseSchemas())
                .extracting("name").containsExactly("");
        assertThat(new GuardDatabaseCatalog("Shop", null, List.of(schema(null, List.of()))).getDatabaseSchemas())
                .extracting("name").containsExactly("");
        assertThat(new GuardDatabaseCatalog("Shop", "public", List.of(schema("", List.of()))).getDatabaseSchemas())
                .extracting("name").containsExactly("public");
    }
}
