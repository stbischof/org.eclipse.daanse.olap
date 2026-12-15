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

import java.util.Objects;
import java.util.Optional;

/**
 * A relationship between two tables of a cube: a row of the from table meets the rows of the to table whose column
 * holds its value.
 *
 * @param fromTable   the name of the table on the many side
 * @param fromColumn  the column of the from table; empty for a measure group, whose rows are facts with no column
 * @param toTable     the name of the table on the other side
 * @param toColumn    the column of the to table, the name column of the attribute the facts reach (their
 *                    granularity)
 * @param cardinality how many rows of the to table one row of the from table meets
 */
public record TableRelationship(String fromTable, Optional<String> fromColumn, String toTable, String toColumn,
        Cardinality cardinality) {

    public TableRelationship {
        Objects.requireNonNull(fromTable, "fromTable");
        Objects.requireNonNull(fromColumn, "fromColumn");
        Objects.requireNonNull(toTable, "toTable");
        Objects.requireNonNull(toColumn, "toColumn");
        Objects.requireNonNull(cardinality, "cardinality");
    }
}
