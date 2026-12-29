/*
* This software is subject to the terms of the Eclipse Public License v1.0
* Agreement, available at the following URL:
* http://www.eclipse.org/legal/epl-v10.html.
* You must accept the terms of that agreement to use this software.
*
* Copyright (c) 2002-2017 Hitachi Vantara..  All rights reserved.
* 
* Contributors:
*  SmartCity Jena - refactor, clean API
*
* ---- All changes after Fork in 2023 ------------------------
*
* Project: Eclipse daanse
*
* Copyright (c) 2023 Contributors to the Eclipse Foundation.
*
* This program and the accompanying materials are made
* available under the terms of the Eclipse Public License 2.0
* which is available at https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
*
* Contributors after Fork in 2023:
*   SmartCity Jena - initial
*   Stefan Bischof (bipolis.org) - initial
*/

package org.eclipse.daanse.olap.api.element;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.db.DatabaseSchema;
import org.eclipse.daanse.olap.api.query.IdentifierSegment;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge;

/**
 * A Catalog is a collection of cubes, shared dimensions, and roles.
 *
 * @author jhyde
 */
public interface Catalog extends MetaElement {

    /**
     * Returns the name of this catalog.
     * 
     * return != null return.length() > 0
     */
    String getName();

    /**
     * Returns the description of this catalog.
     * 
     * @return
     */
    String getDescription();

    /**
     * Returns the uniquely generated id of this catalog.
     */
    String getId();

    /**
     * Returns a list of all cubes in this catalog.
     */
    List<Cube> getCubes();

    /**
     * Creates a CatalogReader without any access control.
     */
    CatalogReader getCatalogReaderWithDefaultRole();

    /**
     * Finds a role with a given name in the current catalog, or returns null if no
     * such role exists.
     */
    Role lookupRole(String role);

    /**
     * Returns this schema's parameters.
     */
    Parameter[] getParameters();

    /**
     * Returns when this schema was last loaded.
     *
     * @return Date and time when this schema was last loaded
     */
    Instant getCatalogLoadDate();

    /**
     * Returns a list of warnings and errors that occurred while loading this
     * schema.
     *
     * @return list of warnings
     */
    List<Exception> getWarnings();

    /**
     * looks up the cubes of this catalog for a cube with the given name.
     * 
     * @param cubeName
     * @return Optional of Cube
     */
    Optional<? extends Cube> lookupCube(String cubeName);

    /** The perspectives of the catalog's cubes, each a name a client queries like a cube's. */
    List<? extends Perspective> getPerspectives();

    /** The perspective of this name, found as a cube's name is: the exact name first, else one that differs in case. */
    Optional<? extends Perspective> lookupPerspective(String perspectiveName);

    Role getDefaultRole();

    NamedSet getNamedSet(String name);

    List<? extends DatabaseSchema> getDatabaseSchemas();

    /**
     * Connection for purposes of parsing and validation. Careful! It won't have the
     * correct locale or access-control profile.
     */
    Connection getInternalConnection();

    NamedSet getNamedSet(IdentifierSegment segment);

    /**
     * What is written about the catalog and its elements beyond the caption and description each carries: the
     * descriptions with their sections, the terms of the glossaries, the concepts of the taxonomies and the domains
     * that hold them. A catalog that knows nothing says so with
     * {@link org.eclipse.daanse.olap.knowledge.CatalogKnowledge#EMPTY}.
     */
    default CatalogKnowledge getKnowledge() {
        return CatalogKnowledge.EMPTY;
    }
}
