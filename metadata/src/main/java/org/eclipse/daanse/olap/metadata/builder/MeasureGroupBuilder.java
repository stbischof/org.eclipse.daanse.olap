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
public final class MeasureGroupBuilder {

    private final String name;
    private final List<MeasureGroupDimensionDef> dimensions = new ArrayList<>();
    private boolean ignoreUnrelated = true;

    MeasureGroupBuilder(String name) {
        this.name = name;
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
     */
    public MeasureGroupBuilder dimensionBy(String usageName,
            ColumnDef foreignKey) {
        dimensions.add(new MeasureGroupDimensionDef(usageName, null,
                UsageJoin.by(foreignKey)));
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
