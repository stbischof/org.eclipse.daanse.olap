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

import org.eclipse.daanse.sql.guard.api.elements.DatabaseCatalog;
import org.eclipse.daanse.sql.guard.api.elements.DatabaseSchema;


public class GuardDatabaseCatalog implements DatabaseCatalog{

    private List<DatabaseSchema> databaseSchemas;
    private String name;


    /**
     * The catalog's database schemas as the guard reads them. A schema the catalog leaves unnamed is the one the
     * database connection is in, as a table without a schema is read in it (Mondrian), and stands under that name: the
     * guard resolves an unqualified table name in the current schema only.
     *
     * @param currentSchema the schema the database connection is in; the empty string when it is not known
     */
    public GuardDatabaseCatalog(String name, String currentSchema,
            List<org.eclipse.daanse.olap.api.element.db.DatabaseSchema> databaseSchemas) {
        this.name = name;
        if (databaseSchemas != null) {
            this.databaseSchemas = databaseSchemas.stream()
                    .map(ds -> (DatabaseSchema) new GuardDatabaseSchema(ds, currentSchema)).toList();
        } else {
            this.databaseSchemas = List.of();
        }
    }

    @Override
    public List<DatabaseSchema> getDatabaseSchemas() {
        return this.databaseSchemas;
    }

    @Override
    public String getName() {
        return this.name;
    }

}
