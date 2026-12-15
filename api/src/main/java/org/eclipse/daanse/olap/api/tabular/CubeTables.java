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

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Level;

/**
 * The tables of a cube in one view, and how they relate, as a role sees them.
 *
 * @param view          the view
 * @param tables        the tables, the dimensions' first, in the cube's order
 * @param relationships the relationships between them
 */
public record CubeTables(TableView view, List<CubeTable> tables, List<TableRelationship> relationships) {

    public CubeTables {
        Objects.requireNonNull(view, "view");
        tables = List.copyOf(tables);
        relationships = List.copyOf(relationships);
    }

    /**
     * The tables of a cube in a view, as the reader's role sees them: a dimension, hierarchy or level the role may not
     * see has no table or column, nor has a member property it may not see.
     */
    public static CubeTables of(CatalogReader reader, Cube cube, TableView view) {
        return DimensionTables.of(reader, cube, view);
    }

    /**
     * The CSDL identifier of a name, as the tables' identifiers are made: what is neither letter nor digit becomes
     * {@code _}, a leading digit gets one in front.
     */
    public static String csdlIdentifier(String name) {
        return DimensionTables.CsdlIdentifiers.identifier(name);
    }

    /**
     * The attribute a level shows in the tables, compared by {@code equals}: {@link Level#attribute()}, but each level
     * of a parent-child hierarchy is one of its own, as Analysis Services names a column per level of the tree, also
     * where the tree reads the key of an attribute another hierarchy shows.
     */
    public static Object attributeOf(Level level) {
        return level.isParentChild() ? level.getUniqueName() : level.attribute();
    }

    /** The table of that name, ignoring case as DAX does. */
    public Optional<CubeTable> table(String name) {
        return tables.stream().filter(t -> t.name().equalsIgnoreCase(name)).findFirst();
    }
}
