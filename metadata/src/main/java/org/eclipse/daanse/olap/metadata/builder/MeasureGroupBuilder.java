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
package org.eclipse.daanse.olap.metadata.builder;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import org.eclipse.daanse.olap.metadata.model.FactRow;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDimensionDef;
import org.eclipse.daanse.olap.metadata.relational.CubeFacts;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.eclipse.daanse.olap.metadata.relational.ColumnDef;
import org.eclipse.daanse.olap.metadata.relational.UsageJoin;

/**
 * Describes a measure group: the dimensions its measures vary by, and what a cell says where they do not. A group
 * that names no dimension varies by all of them, which is what a cube with a single group means.
 */
public final class MeasureGroupBuilder extends ElementBuilder<MeasureGroupBuilder> {

    private final List<MeasureGroupDimensionDef> dimensions = new ArrayList<>();
    private boolean ignoreUnrelated = true;

    MeasureGroupBuilder(String name) {
        super(name);
    }

    public String name() {
        return name;
    }

    /** A dimension usage of the cube this group varies by, as finely as that dimension goes. */
    public MeasureGroupBuilder dimension(String usageName) {
        return dimension(usageName, null);
    }

    /** A dimension usage of the cube this group varies by, and the level its facts reach in it. */
    public MeasureGroupBuilder dimension(String usageName, String granularity) {
        dimensions.add(new MeasureGroupDimensionDef(usageName, granularity));
        return this;
    }

    /**
     * A dimension usage of the cube this group varies by, reached from the group's own fact table by that foreign
     * key -- for a group with facts of its own, whose table carries a key column of its own for the dimension.
     *
     * @param usageName  the usage as the cube names it
     * @param foreignKey the column of the group's fact table that holds the dimension's key
     * @param further    the further columns of a key of several columns, in the order the hierarchy's rows name
     *                   their further primary keys
     */
    /**
     * A dimension usage the group reaches above its key: at the level {@code granularity}, over the
     * dimension's distinct rows there, joined by the foreign keys in the order of the rows' first columns; the levels
     * finer than the granularity, {@code Hierarchy.Level}, say nothing for the group.
     */
    /**
     * A dimension usage the group reaches down to {@code granularity}, the levels finer than it named,
     * {@code Hierarchy.Level}: a cell on one of them says nothing for the group.
     */
    public MeasureGroupBuilder dimension(String usageName, String granularity, List<String> finerLevels) {
        dimensions.add(new MeasureGroupDimensionDef(usageName, granularity, null, null, List.of(), null,
                finerLevels));
        return this;
    }

    public MeasureGroupBuilder dimensionAtGranularity(String usageName, String granularity,
            RelationalSource rows, List<String> finerLevels,
            ColumnDef foreignKey,
            ColumnDef... further) {
        dimensions.add(new MeasureGroupDimensionDef(usageName, granularity,
                UsageJoin.by(foreignKey, further), null,
                List.of(), rows, finerLevels));
        return this;
    }

    public MeasureGroupBuilder dimensionBy(String usageName,
            ColumnDef foreignKey,
            ColumnDef... further) {
        dimensions.add(new MeasureGroupDimensionDef(usageName, null,
                UsageJoin.by(foreignKey, further)));
        return this;
    }

    /**
     * A dimension usage of the cube this group reaches through another one it varies by (Analysis Services' reference
     * dimension): the group's facts join the intermediate usage, whose rows hold this dimension's key in a column.
     *
     * @param usageName    the usage as the cube names it
     * @param intermediate the usage the facts join first
     * @param link         the column of the intermediate's rows that holds this dimension's key
     */
    public MeasureGroupBuilder dimensionThrough(String usageName, String intermediate,
            ColumnDef link) {
        dimensions.add(new MeasureGroupDimensionDef(usageName, null,
                UsageJoin.through(intermediate, link)));
        return this;
    }

    /**
     * A dimension usage of the cube this group reaches through the facts of another group (Analysis Services'
     * many-to-many dimension): the bridge's facts tie a member of a dimension both groups vary by -- an order, an
     * account -- to members of this one, so a fact of this group belongs to many of them, and counts once in a set of
     * them and in the whole.
     *
     * @param usageName   the usage as the cube names it
     * @param bridgeGroup the group of the cube whose facts give the members of the usage
     * @param directSlice the members, as MDX, at which a measure expression of this group reads its measure as stored
     *                    (Analysis Services' DirectSlice); none for no direct slice
     */
    public MeasureGroupBuilder dimensionThroughGroup(String usageName, String bridgeGroup, String... directSlice) {
        dimensions.add(MeasureGroupDimensionDef.throughGroup(usageName, bridgeGroup, List.of(directSlice)));
        return this;
    }

    /**
     * Reads a member of a dimension this group does not vary by as the whole of that dimension, the default (SSAS:
     * true). The value is then right for the whole and repeats in every row of that dimension -- easy to misread,
     * which is why {@link #ignoreUnrelatedDimensions(boolean) false} exists.
     */
    public MeasureGroupBuilder ignoreUnrelatedDimensions() {
        return ignoreUnrelatedDimensions(true);
    }

    /**
     * @param ignore {@code false}: the cell is empty at a dimension the group does not vary by, except at the
     *               dimension's default member -- {@code ValidMeasure} still reads the whole
     */
    public MeasureGroupBuilder ignoreUnrelatedDimensions(boolean ignore) {
        this.ignoreUnrelated = ignore;
        return this;
    }

    List<MeasureGroupDimensionDef> dimensions() {
        return List.copyOf(dimensions);
    }

    private CubeFacts facts;
    private String factSet;
    private Predicate<FactRow> factFilter;

    /**
     * Where the group's facts lie in tables, where they are not the cube's (a measure group per fact table), for an
     * art that reads tables.
     */
    public MeasureGroupBuilder facts(CubeFacts facts) {
        this.facts = facts;
        return this;
    }

    /** The table or join the group's fact rows are read from, for an art that reads tables. */
    public MeasureGroupBuilder facts(RelationalSource source) {
        return facts(CubeFacts.of(source));
    }

    /** The set of facts the group reads, where it is not the cube's, for an art that is handed its facts. */
    public MeasureGroupBuilder factSet(String set) {
        return factSet(set, null);
    }

    /**
     * The set of facts the group reads and which of them: the rows of the set the filter keeps (as a cube's
     * {@code facts(set, filter)}).
     */
    public MeasureGroupBuilder factSet(String set,
            Predicate<FactRow> filter) {
        this.factSet = set;
        this.factFilter = filter;
        return this;
    }

    CubeFacts facts() {
        return facts;
    }

    String factSet() {
        return factSet;
    }

    Predicate<FactRow> factFilter() {
        return factFilter;
    }

    boolean ignoreUnrelated() {
        return ignoreUnrelated;
    }
}
