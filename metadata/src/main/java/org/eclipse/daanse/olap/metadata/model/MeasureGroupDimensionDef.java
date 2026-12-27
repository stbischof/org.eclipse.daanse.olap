/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.metadata.model;

import java.util.List;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.eclipse.daanse.olap.metadata.relational.UsageJoin;

/**
 * A dimension a measure group varies by, and how finely.
 *
 * @param usage       the name of the dimension usage in the cube
 * @param granularity the name of the level the facts of the group reach in it, or null for the lowest
 *                    level there is. Above the lowest level the facts are already summed up: a group whose
 *                    time granularity is the month says nothing about a single day, and a client that asks
 *                    for one is told so rather than shown a number that was never measured
 * @param join        how the facts of the group reach the dimension, for a group with a fact table of its own: its
 *                    foreign key there; {@code null} where the cube usage's join stands
 * @param throughGroup the group whose facts bridge the facts of this one to the dimension, for a many-to-many
 *                    dimension (Analysis Services' ManyToManyMeasureGroupDimension): a fact of this group belongs to
 *                    every member the bridge's facts give the member it shares with them, and counts once in a set of
 *                    them; {@code null} for a dimension the facts reach themselves
 * @param directSlice the members, as MDX, at which a measure expression of the group reads its measure as stored
 *                    rather than through the bridge (Analysis Services' DirectSlice: sales in US dollars at the
 *                    dollar, whose rate is 1); empty for none, and for a dimension the facts reach themselves
 * @param rows        the rows of the dimension the group joins where it reaches it above its key: its
 *                    distinct rows at the granularity, the columns of the granularity's key first, in the order of the
 *                    join's foreign keys; {@code null} for the dimension's own rows
 * @param finerLevels the levels finer than the granularity, {@code Hierarchy.Level} by name, across the dimension's
 *                    hierarchies: a cell on one of them says nothing for the group (the months under the quarters of
 *                    a quota planned by quarter); empty for none
 */
public record MeasureGroupDimensionDef(String usage, String granularity,
        UsageJoin join, String throughGroup,
        List<String> directSlice, RelationalSource rows,
        List<String> finerLevels) {

    public MeasureGroupDimensionDef {
        directSlice = directSlice == null ? List.of() : List.copyOf(directSlice);
        finerLevels = finerLevels == null ? List.of() : List.copyOf(finerLevels);
    }

    public MeasureGroupDimensionDef(String usage, String granularity,
            UsageJoin join, String throughGroup,
            List<String> directSlice) {
        this(usage, granularity, join, throughGroup, directSlice, null, List.of());
    }

    /** A dimension the group varies by, or reaches through a bridge group, without a direct slice. */
    public MeasureGroupDimensionDef(String usage, String granularity,
            UsageJoin join, String throughGroup) {
        this(usage, granularity, join, throughGroup, List.of());
    }

    /** A dimension the group varies by, joined as that says; {@code null} for the cube usage's join. */
    public MeasureGroupDimensionDef(String usage, String granularity,
            UsageJoin join) {
        this(usage, granularity, join, null);
    }

    /** A dimension the group varies by, joined as the cube usage says. */
    public MeasureGroupDimensionDef(String usage, String granularity) {
        this(usage, granularity, null, null);
    }

    /** A dimension the group reaches through the facts of a bridge group, each of its facts to many members. */
    public static MeasureGroupDimensionDef throughGroup(String usage, String bridgeGroup) {
        return new MeasureGroupDimensionDef(usage, null, null, bridgeGroup);
    }

    /** As {@link #throughGroup(String, String)}, with the members a measure expression reads as stored at. */
    public static MeasureGroupDimensionDef throughGroup(String usage, String bridgeGroup,
            List<String> directSlice) {
        return new MeasureGroupDimensionDef(usage, null, null, bridgeGroup, directSlice);
    }

    /** Whether a fact of the group belongs to many members of the dimension, through a bridge group. */
    public boolean isManyToMany() {
        return throughGroup != null;
    }

    /** A dimension the group varies by as finely as the dimension goes. */
    public static MeasureGroupDimensionDef of(String usage) {
        return new MeasureGroupDimensionDef(usage, null);
    }
}
