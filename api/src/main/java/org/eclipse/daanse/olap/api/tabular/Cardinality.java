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

/** How many rows of the one table of a relationship meet one row of the other. */
public enum Cardinality {

    /** Each row of the from table meets one row of the to table at most; a row of the to table meets many. */
    MANY_TO_ONE,

    /** A row of the from table meets many rows of the to table (a group reaching a dimension through a bridge). */
    MANY_TO_MANY
}
