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
package org.eclipse.daanse.olap.api.connection;

import java.util.List;

import org.eclipse.daanse.mdx.model.api.select.SelectWithClause;
import org.eclipse.daanse.olap.api.element.Catalog;

/**
 * The calculated members and named sets a session created with CREATE MEMBER and CREATE SET, per cube. Every later
 * statement of the session reads them as if it had named them in its WITH clause, until DROP or the end of the session.
 * A query's own WITH MEMBER of the same name takes precedence over a session member; a WITH SET named like a session
 * set is refused, as Analysis Services refuses it.
 */
public interface SessionFormulas {

    /** What an entry creates. */
    enum Kind {
        MEMBER, SET
    }

    /**
     * One created object.
     *
     * @param cube       the cube it belongs to
     * @param kind       member or set
     * @param name       the unique name of a member or the name of a set, the cube left out
     * @param body       what a query takes it by: the member's or set's body; for a static set, the set of the members
     *                   it held when it was created
     * @param hidden     whether the schema rowsets leave it out
     * @param dynamic    whether a set is evaluated in the context of each query rather than once
     * @param expression the expression as the engine read it, for the schema rowsets
     */
    record Entry(String cube, Kind kind, String name, SelectWithClause body, boolean hidden, boolean dynamic,
            String expression) {
    }

    /** The objects of that cube, in the order they were created. */
    List<Entry> of(String cube);

    /** The object of that cube, kind and name, case ignored, or {@code null}. */
    Entry find(String cube, Kind kind, String name);

    /** Keeps an object; one of the same cube, kind and name is replaced. The objects of the cube count as unchecked. */
    void put(Entry entry);

    /** Forgets an object. */
    void remove(Entry entry);

    /**
     * The catalog the objects of that cube were last checked against, or {@code null} when they are unchecked. A
     * catalog read anew may no longer hold what an object names; whoever reads the objects checks them again when its
     * catalog is another one.
     */
    Catalog checkedAgainst(String cube);

    /** Notes that the objects of that cube, as they stand now, resolve against that catalog. */
    void checkedAgainst(String cube, Catalog catalog);
}
