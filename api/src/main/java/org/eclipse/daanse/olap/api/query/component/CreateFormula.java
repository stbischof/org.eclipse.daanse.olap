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

import org.eclipse.daanse.mdx.model.api.select.SelectWithClause;

/**
 * A CREATE MEMBER or CREATE SET statement: a calculated member or named set the session keeps for its later
 * statements ({@link org.eclipse.daanse.olap.api.connection.SessionFormulas}).
 */
public non-sealed interface CreateFormula extends QueryComponent {

    /** The cube named before the member or set, or {@code null} for CURRENTCUBE: the cube the request names. */
    String getCubeName();

    /** The member's or set's body, as a WITH clause has it: its name without the cube, its expression, properties. */
    SelectWithClause getBody();

    /** Whether the schema rowsets leave the object out (CREATE HIDDEN SET). */
    boolean isHidden();

    /** Whether a set is evaluated in the context of each query (DYNAMIC) rather than once when it is created. */
    boolean isDynamic();
}
