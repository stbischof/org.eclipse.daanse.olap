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

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Which columns a level reads its members from: the key, and where they differ from it, the name, the caption, the
 * value and the order. The binding of a level to columns; a level whose members come through a member source has none.
 *
 * <p>A key of several columns identifies a member by all of them together, as Analysis Services' KeyColumns do: a city
 * by its name and its state, where two states have a city of one name. The member's key is then the list of the
 * values in the order of the columns, and its unique name says it by key, {@code [City].[City].&[Neustadt]&[SN]}; a
 * level keyed so names its members by a column of its own.
 *
 * @param keys        the columns that identify a member, one or more, in the order the key lists its parts
 * @param name        the column the member's name is read from; {@code null} for the key (one key column only)
 * @param caption     the column the caption is read from; {@code null} for the name
 * @param value       the column a member's value is read from, as Analysis Services' ValueColumn: what MEMBER_VALUE
 *                    and {@code .MemberValue} answer, typed as the column is; {@code null} for the name (a date key
 *                    for its date)
 * @param ordinals    the columns members are ordered by, first one first; empty for the key
 * @param sourceAlias the alias of the hierarchy's source the columns lie in, where that source is a join of a table
 *                    with itself and the table name does not say; {@code null} otherwise
 * @param captions  the caption of a member in a language, a column per language (Analysis Services: the CaptionColumn
 *                  of an AttributeTranslation); a client asking in that language sees it, in another the caption
 */
public record LevelColumns(List<ColumnDef> keys, ColumnDef name, ColumnDef caption, ColumnDef value,
        List<OrderedColumnDef> ordinals, String sourceAlias, Map<Locale, ColumnDef> captions) {

    public LevelColumns {
        keys = List.copyOf(keys);
        if (keys.isEmpty()) {
            throw new IllegalArgumentException("a level is keyed by one column at least");
        }
        ordinals = List.copyOf(ordinals);
        captions = captions == null ? Map.of() : Map.copyOf(captions);
    }

    /** The columns of a level without a caption column per language. */
    public LevelColumns(List<ColumnDef> keys, ColumnDef name, ColumnDef caption, ColumnDef value,
            List<OrderedColumnDef> ordinals, String sourceAlias) {
        this(keys, name, caption, value, ordinals, sourceAlias, Map.of());
    }

    public static LevelColumns of(ColumnDef key) {
        return new LevelColumns(List.of(key), null, null, null, List.of(), null);
    }

    /** A level keyed by one column. */
    public static LevelColumns of(ColumnDef key, ColumnDef name, ColumnDef caption, List<OrderedColumnDef> ordinals,
            String sourceAlias) {
        return new LevelColumns(List.of(key), name, caption, null, ordinals, sourceAlias);
    }

    /** The first column of the key: the whole key of a level keyed by one column. */
    public ColumnDef firstKey() {
        return keys.get(0);
    }

    /** Whether the key has more than one column. */
    public boolean keyedBySeveral() {
        return keys.size() > 1;
    }

    public Optional<ColumnDef> nameColumn() {
        return Optional.ofNullable(name);
    }

    public Optional<ColumnDef> captionColumn() {
        return Optional.ofNullable(caption);
    }

    public Optional<ColumnDef> valueColumn() {
        return Optional.ofNullable(value);
    }
}
