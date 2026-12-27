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
package org.eclipse.daanse.olap.element.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.db.DatabaseColumn;
import org.eclipse.daanse.olap.api.element.db.DatabaseForeignKey;
import org.eclipse.daanse.olap.api.element.db.DatabaseKey;
import org.eclipse.daanse.olap.api.element.db.DatabaseTable;
import org.junit.jupiter.api.Test;

/** What a database element answers when nothing overrides it: no keys, NO ACTION rules, a key name only where there is one. */
class DatabaseElementDefaultsTest {

    static DatabaseTable table(String name, DatabaseKey primaryKey) {
        return new DatabaseTable() {
            @Override
            public String getName() {
                return name;
            }

            @Override
            public List<DatabaseColumn> getDbColumns() {
                return List.of();
            }

            @Override
            public String getDescription() {
                return null;
            }

            @Override
            public Optional<DatabaseKey> getPrimaryKey() {
                return Optional.ofNullable(primaryKey);
            }
        };
    }

    static DatabaseForeignKey foreignKeyTo(DatabaseTable target) {
        return new DatabaseForeignKey() {
            @Override
            public String getName() {
                return "fk";
            }

            @Override
            public List<DatabaseColumn> getColumns() {
                return List.of();
            }

            @Override
            public DatabaseTable getReferencedTable() {
                return target;
            }

            @Override
            public List<DatabaseColumn> getReferencedColumns() {
                return List.of();
            }
        };
    }

    @Test
    void aTableHasNoPrimaryKeyAndNoForeignKeys() {
        DatabaseTable plain = new DatabaseTable() {
            @Override
            public String getName() {
                return "t";
            }

            @Override
            public List<DatabaseColumn> getDbColumns() {
                return List.of();
            }

            @Override
            public String getDescription() {
                return null;
            }
        };
        assertThat(plain.getPrimaryKey()).isEmpty();
        assertThat(plain.getForeignKeys()).isEmpty();
    }

    @Test
    void aForeignKeyHasNoActionRulesAndNamesTheTargetsPrimaryKeyWhereThereIsOne() {
        DatabaseKey pk = new DatabaseKeyImpl("pk_target", List.of());
        DatabaseForeignKey toKeyed = foreignKeyTo(table("target", pk));
        assertThat(toKeyed.getUpdateRule()).isEqualTo("NO ACTION");
        assertThat(toKeyed.getDeleteRule()).isEqualTo("NO ACTION");
        assertThat(toKeyed.getReferencedKeyName()).isEqualTo("pk_target");

        assertThat(foreignKeyTo(table("bare", null)).getReferencedKeyName()).isNull();
        assertThat(foreignKeyTo(null).getReferencedKeyName()).isNull();
    }
}
