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
package org.eclipse.daanse.olap.metadata.relational;

/**
 * How the facts reach a dimension through another one, as Analysis Services' reference dimension does: the
 * facts join the intermediate usage, and a column of the intermediate's rows holds the key of this
 * dimension's rows -- sales of a shop reach the geography through the shop's geography key, a
 * snowflake of fact, shop and geography.
 *
 * @param usage the usage the facts join first, a dimension the same group varies by with a foreign key of its
 *              own
 * @param link  the column of the intermediate's rows that holds the key of this dimension's rows
 */
public record ReferenceJoin(String usage, ColumnDef link) {
}
