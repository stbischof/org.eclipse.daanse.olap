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
 *   SmartCity Jena, Stefan Bischof - initial
 *
 */
package org.eclipse.daanse.olap.guard;

import java.util.List;

import org.eclipse.daanse.sql.guard.api.elements.DatabaseSchema;
import org.eclipse.daanse.sql.guard.api.elements.DatabaseTable;

public class GuardDatabaseSchema implements DatabaseSchema{

    private List<DatabaseTable> databaseTables;
    private String name;


    /** A schema the catalog leaves unnamed stands under the name of the schema the connection is in. */
    public GuardDatabaseSchema(org.eclipse.daanse.olap.api.element.db.DatabaseSchema ds, String currentSchema) {
        this.name = ds.getName() == null || ds.getName().isEmpty() ? (currentSchema == null ? "" : currentSchema)
                : ds.getName();
        if (ds.getDbTables() != null) {
            this.databaseTables = ds.getDbTables().stream().map(t -> (DatabaseTable) new GuardDatabaseTable(t)).toList();
        } else {
            this.databaseTables = List.of();
        }
    }

    @Override
    public List<DatabaseTable> getDatabaseTables() {
        return this.databaseTables;
    }

    @Override
    public String getName() {
        return this.name;
    }

}
