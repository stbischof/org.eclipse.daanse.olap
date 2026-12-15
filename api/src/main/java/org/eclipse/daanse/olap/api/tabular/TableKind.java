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

/** What a table of a cube stands for. */
public enum TableKind {

    /** A dimension of the cube: its rows are the members of the key attribute. */
    DIMENSION,

    /** A member class of a dimension of the cube: its rows are its members, once each. */
    MEMBER_CLASS,
    /** A measure group: keyed by a hidden row number, it holds the group's measures and has no other column. */
    MEASURE_GROUP,

    /** The hidden table of the measures, holding the calculated measures of no group. */
    MEASURES
}
