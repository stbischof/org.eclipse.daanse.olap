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
 */
package org.eclipse.daanse.olap.metadata.relational;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Where a hierarchy's members lie: the source its rows come from and the column the facts join it by. The binding
 * of a hierarchy to tables; a hierarchy that reads its members from the fact rows themselves has a source of
 * {@code null} and is read from the cube's facts.
 *
 * @param source          what the member rows are read from; {@code null} for the cube's facts
 * @param primaryKey      the column of the source a fact's foreign key points at
 * @param primaryKeyTable the alias of the source the primary key lies in, where the source is a join;
 *                        {@code null} for a single table
 * @param uniqueKeyLevel  the level whose key alone tells a row of the source apart, so reading the rows down to it
 *                        needs no GROUP BY (Mondrian uniqueKeyLevelName); {@code null} for none
 * @param furtherPrimaryKeys the further columns of a key of several columns (an order line: number and line), in the
 *                        order a usage's further foreign keys name them; empty for a key of one column
 */
public record HierarchyRows(RelationalSource source, ColumnDef primaryKey, String primaryKeyTable,
        String uniqueKeyLevel, List<ColumnDef> furtherPrimaryKeys) {

    public HierarchyRows {
        furtherPrimaryKeys = furtherPrimaryKeys == null ? List.of() : List.copyOf(furtherPrimaryKeys);
    }

    public HierarchyRows(RelationalSource source, ColumnDef primaryKey, String primaryKeyTable,
            String uniqueKeyLevel) {
        this(source, primaryKey, primaryKeyTable, uniqueKeyLevel, List.of());
    }

    public HierarchyRows(RelationalSource source, ColumnDef primaryKey, String primaryKeyTable) {
        this(source, primaryKey, primaryKeyTable, null, List.of());
    }

    /** Every column of the key, the first one first. */
    public List<ColumnDef> primaryKeys() {
        List<ColumnDef> all = new ArrayList<>();
        if (primaryKey != null) {
            all.add(primaryKey);
        }
        all.addAll(furtherPrimaryKeys);
        return List.copyOf(all);
    }

    public Optional<RelationalSource> ownSource() {
        return Optional.ofNullable(source);
    }
}
