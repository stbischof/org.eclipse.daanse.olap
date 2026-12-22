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
package org.eclipse.daanse.olap.api.query.component;

import java.util.List;

import org.eclipse.daanse.olap.api.connection.SessionFormulas;

/** A DROP MEMBER or DROP SET statement: objects the session created and is to forget. */
public non-sealed interface DropFormula extends QueryComponent {

    /** Whether members or sets are dropped. */
    SessionFormulas.Kind getKind();

    /** The objects, in the order written. */
    List<Name> getNames();

    /**
     * One object of the statement.
     *
     * @param cube the cube named before it, or {@code null} for CURRENTCUBE: the cube the request names
     * @param name the unique name of the member or the name of the set, the cube left out
     */
    record Name(String cube, String name) {
    }
}
