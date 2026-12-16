/*
 * Copyright (c) 2025 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.result;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.result.Datatype;
import org.eclipse.daanse.olap.api.result.IDaanseOlap4jProperty;
import org.eclipse.daanse.olap.api.result.Property;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.element.PropertyBase;

public class PropertyImpl implements IDaanseOlap4jProperty {

    /**
     * Map of member properties that are built into Mondrian but are not in the
     * olap4j standard.
     */
    static final Map<String, Property> MEMBER_EXTENSIONS =
        new LinkedHashMap<>();

    /**
     * Map of cell properties that are built into Mondrian but are not in the
     * olap4j standard.
     */
    static final Map<String, Property> CELL_EXTENSIONS =
        new LinkedHashMap<>();

    static {
        // Build set of names of olap4j standard member properties.
        final Set<String> memberNames = new HashSet<>();
        for (Property property : Property.StandardMemberProperty.values()) {
            memberNames.add(property.getName());
        }

        final Set<String> cellNames = new HashSet<>();
        for (Property property : Property.StandardCellProperty.values()) {
            cellNames.add(property.getName());
        }

         Map<String,StandardProperty> map=    StandardProperty.STANDARD_PROPERTIES
        .stream().sorted((p1,p2)->p1.getName().compareTo(p2.getName())).collect(Collectors.toMap(p-> p.getName(),p->p));
      
        for (Map.Entry<String,StandardProperty> e
            : map.entrySet()
            )
        {
            PropertyBase o = e.getValue();
            if (o.isMemberProperty()
                && !memberNames.contains(o.getName()))
            {
                MEMBER_EXTENSIONS.put(
                    o.getName(),
                    new PropertyImpl(o));
            }
            if (o.isCellProperty()
                && !cellNames.contains(o.getName()))
            {
                CELL_EXTENSIONS.put(
                    o.getName(),
                    new PropertyImpl(o));
            }
        }
    }

    final org.eclipse.daanse.olap.api.element.Property property;

    Level level;

    PropertyImpl(org.eclipse.daanse.olap.api.element.Property property) {
        this.property = property;
    }

    PropertyImpl(org.eclipse.daanse.olap.api.element.Property property, Level level) {
        this(property);
        this.level = level;
    }


    @Override
    public String getName() {
        return property.getName();
    }

    @Override
    public Datatype getDatatype() {
        switch (property.getType()) {
            case TYPE_BOOLEAN:
                return Datatype.BOOLEAN;
            case TYPE_NUMERIC:
                return Datatype.DOUBLE;
            case TYPE_INTEGER:
                return Datatype.INTEGER;
            case TYPE_LONG:
                return Datatype.LARGE_INTEGER;
            case TYPE_STRING:
                return Datatype.STRING;
            case TYPE_OTHER:
                return Datatype.VARIANT;
            default:
                throw new RuntimeException("unexpected: " + property.getType());
        }
    }

    @Override
    public Set<TypeFlag> getType() {
        return property.isCellProperty()
            ?Property.TypeFlag.CELL_TYPE_FLAG
            :Property.TypeFlag.MEMBER_TYPE_FLAG;
    }

    @Override
    public String getCaption() {
        // todo: i18n
        return property.getCaption();
    }

    @Override
    public Level getLevel() {
        return level;
    }
}
