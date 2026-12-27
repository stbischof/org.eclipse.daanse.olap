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
 * How a cube's facts reach a dimension it uses: the fact column that holds the key of a member, and, where the
 * facts stop above the leaves, the level they reach. The binding of a dimension usage to the fact table; a usage
 * whose hierarchies read the fact rows themselves needs no foreign key.
 *
 * @param foreignKey  the fact column holding the member key; {@code null} when the dimension's columns are fact
 *                    columns
 * @param level       the level the facts join to, where it is not the lowest; {@code null} for the lowest
 * @param usagePrefix a prefix put before the dimension's column aliases, where one dimension is used twice in one
 *                    fact table; {@code null} for none
 * @param through     the dimension the facts reach this one through, for a reference dimension; {@code null} where
 *                    the facts reach it themselves
 * @param furtherForeignKeys the further fact columns of a key of several columns, each joined to the further primary
 *                    key of the hierarchy's rows at its place ({@link HierarchyRows#furtherPrimaryKeys()}); empty for a
 *                    key of one column
 */
public record UsageJoin(ColumnDef foreignKey, String level, String usagePrefix, ReferenceJoin through,
        List<ColumnDef> furtherForeignKeys) {

    public UsageJoin {
        // the facts reach the dimension themselves or through another one, never both ways
        if (through != null && (foreignKey != null || level != null || usagePrefix != null)) {
            throw new IllegalArgumentException("a dimension reached through " + through.usage()
                    + " is reached by no foreign key, level or prefix of its own");
        }
        furtherForeignKeys = furtherForeignKeys == null ? List.of() : List.copyOf(furtherForeignKeys);
        if (foreignKey == null && !furtherForeignKeys.isEmpty()) {
            throw new IllegalArgumentException("further foreign keys need a first one");
        }
    }

    /** A join by a key of one column. */
    public UsageJoin(ColumnDef foreignKey, String level, String usagePrefix, ReferenceJoin through) {
        this(foreignKey, level, usagePrefix, through, List.of());
    }

    /** A join by a foreign key, of one column or, with {@code further}, of several. */
    public static UsageJoin by(ColumnDef foreignKey, ColumnDef... further) {
        return new UsageJoin(foreignKey, null, null, null, List.of(further));
    }

    /** Every fact column of the key, the first one first; empty for a join through another dimension. */
    public List<ColumnDef> foreignKeys() {
        if (foreignKey == null) {
            return List.of();
        }
        List<ColumnDef> all = new ArrayList<>();
        all.add(foreignKey);
        all.addAll(furtherForeignKeys);
        return List.copyOf(all);
    }

    /**
     * A dimension the facts reach through the usage {@code usage}, whose rows hold this dimension's key in the column
     * {@code link} (a reference dimension).
     */
    public static UsageJoin through(String usage, ColumnDef link) {
        return new UsageJoin(null, null, null, new ReferenceJoin(usage, link));
    }

    public Optional<ReferenceJoin> reference() {
        return Optional.ofNullable(through);
    }

    public Optional<ColumnDef> foreignKeyColumn() {
        return Optional.ofNullable(foreignKey);
    }
}
