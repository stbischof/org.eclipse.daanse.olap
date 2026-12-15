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

/** What the values of a column of a cube's table are. */
public enum ColumnKind {

    /** The row number a measure group's table is keyed by; hidden, of no value a query reads. */
    ROW_NUMBER,

    /** The names of the members of an attribute: {@code [City]}. */
    NAME,

    /** One part of the members' key: {@code [City.Key0]}, {@code [City.Key1]}, ...; hidden. */
    KEY,

    /** The unique name of a member, where its key does not identify it: {@code [City.UniqueName]}; hidden. */
    UNIQUE_NAME,

    /** The value of a member (MEMBER_VALUE) where it has a column of its own: {@code [City.Value]}. */
    VALUE,

    /**
     * A value of the members of an attribute that has no hierarchy of its own (a member property): hidden
     * {@code [City.Inhabitants]}, grouped by the key of the attribute it belongs to.
     */
    PROPERTY
}
