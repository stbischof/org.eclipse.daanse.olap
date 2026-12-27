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

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.element.db.DatabaseColumn;
import org.eclipse.daanse.olap.api.element.db.DatabaseForeignKey;
import org.junit.jupiter.api.Test;

/** A table composed in the model: a set primary key wins, the same foreign key is taken once, lists are copies. */
class DatabaseTableCompositionTest {

    static DatabaseColumn column(String name) {
        DatabaseColumnImpl column = new DatabaseColumnImpl();
        column.setName(name);
        return column;
    }

    final DatabaseColumn a = column("a");
    final DatabaseColumn b = column("b");
    final DatabaseTableImpl target = new DatabaseTableImpl();
    final DatabaseTableImpl table = new DatabaseTableImpl();

    @Test
    void aSetPrimaryKeyWinsAgainstADerivedOne() {
        table.setPrimaryKey(new DatabaseKeyImpl("declared", List.of(a)));
        table.setPrimaryKeyIfAbsent(new DatabaseKeyImpl("derived", List.of(b)));
        assertThat(table.getPrimaryKey()).get().extracting("name").isEqualTo("declared");

        DatabaseTableImpl other = new DatabaseTableImpl();
        other.setPrimaryKeyIfAbsent(new DatabaseKeyImpl("derived", List.of(b)));
        assertThat(other.getPrimaryKey()).get().extracting("name").isEqualTo("derived");
    }

    @Test
    void theSameForeignKeyIsTakenOnceAndTheSameColumnsInAnotherOrderAreASecond() {
        table.addForeignKey(new DatabaseForeignKeyImpl("fk1", List.of(a, b), target, List.of()));
        table.addForeignKey(new DatabaseForeignKeyImpl("fk1 again", List.of(column("a"), column("b")), target, List.of()));
        assertThat(table.getForeignKeys()).hasSize(1);

        table.addForeignKey(new DatabaseForeignKeyImpl("fk2", List.of(b, a), target, List.of()));
        assertThat(table.getForeignKeys()).hasSize(2);
    }

    @Test
    void theListsAreCopiesALaterChangeDoesNotReachThem() {
        List<DatabaseColumn> columns = new ArrayList<>(List.of(a));
        DatabaseForeignKeyImpl key = new DatabaseForeignKeyImpl("fk", columns, target, columns);
        columns.add(b);
        assertThat(key.getColumns()).hasSize(1);
        assertThat(key.getReferencedColumns()).hasSize(1);

        table.addForeignKey(key);
        List<DatabaseForeignKey> keys = table.getForeignKeys();
        table.addForeignKey(new DatabaseForeignKeyImpl("fk2", List.of(b), target, List.of()));
        assertThat(keys).hasSize(1);
    }

    @Test
    void aMissingKeyNameFallsBackToTheTargetsPrimaryKeyOrNull() {
        target.setPrimaryKey(new DatabaseKeyImpl("pk_target", List.of(a)));
        assertThat(new DatabaseForeignKeyImpl("fk", List.of(a), target, List.of()).getReferencedKeyName())
                .isEqualTo("pk_target");
        assertThat(new DatabaseForeignKeyImpl("fk", List.of(a), target, List.of(), "named").getReferencedKeyName())
                .isEqualTo("named");
        assertThat(new DatabaseForeignKeyImpl("fk", List.of(a), null, List.of()).getReferencedKeyName()).isNull();
    }
}
