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

import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Property;

/**
 * A column of a cube's table and what it reads in the cube.
 *
 * @param name      the name DAX writes, {@code City.Key0}; unique in its table, ignoring case
 * @param csdlName  the identifier CSDL writes, {@code City_Key0}; unique in its table and unlike the table's
 * @param kind      what the values are
 * @param keyPart   for a {@link ColumnKind#KEY} column the part of the key, from 0; else -1
 * @param hidden    whether a client is shown the column; a hidden column is still read by a query
 * @param type      the kind of the values
 * @param level     the level whose members give the values; empty for the row number
 * @param property  for a {@link ColumnKind#PROPERTY} column the member property; else empty
 * @param attribute the name of the attribute's name column the column belongs to; the column's own name for a name
 *                  column, empty for the row number
 * @param groupBy   the columns that identify the value's member (CSDL GroupBy): its key, or its unique name
 * @param relatedTo the columns of the attributes and properties a member of this attribute has one value of (CSDL
 *                  RelatedTo); only for a name column
 * @param orderBy   the columns the values are ordered by (CSDL OrderBy); empty for the values themselves
 */
public record TableColumn(String name, String csdlName, ColumnKind kind, int keyPart, boolean hidden,
        Property.Datatype type, Optional<Level> level, Optional<Property> property, Optional<String> attribute,
        List<String> groupBy, List<String> relatedTo, List<String> orderBy) {

    public TableColumn {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(csdlName, "csdlName");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(property, "property");
        Objects.requireNonNull(attribute, "attribute");
        groupBy = List.copyOf(groupBy);
        relatedTo = List.copyOf(relatedTo);
        orderBy = List.copyOf(orderBy);
    }
}
