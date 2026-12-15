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
package org.eclipse.daanse.olap.api.tabular;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.MeasureGroup;

/**
 * A table of a cube.
 *
 * @param name         the name DAX writes, the dimension's or the group's; unique among the tables, ignoring case
 * @param csdlName     the identifier CSDL writes, unique among the tables
 * @param kind         what the table stands for
 * @param hidden       whether a client is shown the table; a hidden table is still read by a query
 * @param columns      the columns, in the order a client lists them
 * @param key          the names of the columns that identify a row
 * @param measures     the measures the table holds
 * @param dimension    the dimension of a {@link TableKind#DIMENSION} or {@link TableKind#MEMBER_CLASS} table
 * @param measureGroup the group of a {@link TableKind#MEASURE_GROUP} table; empty for the one group of a cube that
 *                     names none
 * @param memberClass  the level standing for the class of a {@link TableKind#MEMBER_CLASS} table
 */
public record CubeTable(String name, String csdlName, TableKind kind, boolean hidden, List<TableColumn> columns,
        List<String> key, List<TableMeasure> measures, Optional<Dimension> dimension,
        Optional<MeasureGroup> measureGroup, Optional<Level> memberClass) {

    public CubeTable {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(csdlName, "csdlName");
        Objects.requireNonNull(kind, "kind");
        columns = List.copyOf(columns);
        key = List.copyOf(key);
        measures = List.copyOf(measures);
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(measureGroup, "measureGroup");
        Objects.requireNonNull(memberClass, "memberClass");
    }

    /** The column of that name, ignoring case as DAX does. */
    public Optional<TableColumn> column(String columnName) {
        return columns.stream().filter(c -> c.name().equalsIgnoreCase(columnName)).findFirst();
    }

    /** The measure of that name, ignoring case as DAX does. */
    public Optional<TableMeasure> measure(String measureName) {
        return measures.stream().filter(m -> m.name().equalsIgnoreCase(measureName)).findFirst();
    }
}
