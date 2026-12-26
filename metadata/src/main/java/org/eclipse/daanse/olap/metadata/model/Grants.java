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

import org.eclipse.daanse.olap.metadata.relational.DatabaseSchemaDef;
import org.eclipse.daanse.olap.metadata.relational.PhysicalColumnDef;
import org.eclipse.daanse.olap.metadata.relational.TableDef;

/** What a role grants, from the catalog down to members. All names are MDX text. */
public final class Grants {

    private Grants() {
    }

    /**
     * @param write whether the role may write values into the cube (SSAS CubePermission Write); none unless granted,
     *              as in SSAS -- a role that holds the whole catalog writes everywhere
     */
    public record CubeGrant(String cube, Access.Cube access, List<DimensionGrant> dimensions,
            List<HierarchyGrant> hierarchies, boolean write) {

        public CubeGrant {
            dimensions = List.copyOf(dimensions);
            hierarchies = List.copyOf(hierarchies);
        }

        public CubeGrant(String cube, Access.Cube access, List<DimensionGrant> dimensions,
                List<HierarchyGrant> hierarchies) {
            this(cube, access, dimensions, hierarchies, false);
        }
    }

    public record DimensionGrant(String dimension, Access.Cube access) {
    }

    /**
     * @param topLevel      the highest level the role sees; {@code null} for the top
     * @param bottomLevel   the lowest level the role sees; {@code null} for the bottom
     * @param defaultMember where the hierarchy stands for the role when a query names nothing of it (SSAS: the
     *                      DefaultMember of an attribute permission); {@code null} for the hierarchy's own default, or
     *                      the aggregate of the roots the role sees
     * @param throughRows   another hierarchy of the dimension whose grant decides this one through the rows they share
     *                      (SSAS: an attribute permission restricts the other attributes of its dimension): a member
     *                      the role sees stands in a row with a member of that hierarchy the role sees, its totals
     *                      are that hierarchy's and {@code rollup} is not read; {@code null} for a grant of its own
     */
    public record HierarchyGrant(String hierarchy, Access.Hierarchy access, String topLevel, String bottomLevel,
            Access.Rollup rollup, List<MemberGrant> members, String defaultMember, String throughRows) {

        public HierarchyGrant {
            members = List.copyOf(members);
        }

        public HierarchyGrant(String hierarchy, Access.Hierarchy access, String topLevel, String bottomLevel,
                Access.Rollup rollup, List<MemberGrant> members, String defaultMember) {
            this(hierarchy, access, topLevel, bottomLevel, rollup, members, defaultMember, null);
        }

        public HierarchyGrant(String hierarchy, Access.Hierarchy access, String topLevel, String bottomLevel,
                Access.Rollup rollup, List<MemberGrant> members) {
            this(hierarchy, access, topLevel, bottomLevel, rollup, members, null, null);
        }
    }

    public record MemberGrant(String member, Access.Member access) {
    }

    /** What a role may read of a database schema, and below it of its tables. */
    public record DatabaseSchemaGrant(DatabaseSchemaDef schema, Access.Database access,
            List<TableGrant> tables) {

        public DatabaseSchemaGrant {
            tables = List.copyOf(tables);
        }
    }

    /** What a role may read of a table, and below it of its columns. */
    public record TableGrant(TableDef table, Access.Database access, List<ColumnGrant> columns) {

        public TableGrant {
            columns = List.copyOf(columns);
        }
    }

    /** Whether a role may read a column; {@code CUSTOM} is no answer for a column. */
    public record ColumnGrant(PhysicalColumnDef column, Access.Database access) {

        public ColumnGrant {
            if (access == Access.Database.CUSTOM) {
                throw new IllegalArgumentException("column " + column + ": a column is read or not, CUSTOM says nothing");
            }
        }
    }
}
