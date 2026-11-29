/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.runtime;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.result.Axis;
import org.eclipse.daanse.olap.api.result.DrillThroughRows;

/**
 * The rows behind a cell, as a source family delivers them by itself. A cube whose family implements it is
 * asked before the context's {@code DrillThroughSource}: that SPI names a cell by references and knows
 * neither the fields of a RETURN clause nor the extended context, and a relational family needs both -- it
 * picks columns from the fields, adds the levels below the cell's members, and turns a slicer of several
 * positions into a predicate. The members are the runtime's own, as for {@link LoadsCells}.
 */
public interface RowsBehindCells {

    /**
     * One drill-through.
     *
     * @param coordinates     the members the cell stands for, a renaming formula replaced by its member
     * @param slicer          the slicer of the result the cell belongs to
     * @param queried         the cube the query reads
     * @param execution       the execution the cell was worked out in
     * @param fields          the fields of a RETURN clause, empty for every column
     * @param extendedContext whether the levels below the cell's members are added as columns
     * @param maxRows         the most rows to hand back, 0 or less for all
     * @param firstRow        the first row to hand back, 1-based; 0 or 1 from the start
     */
    record Ask(Member[] coordinates, Axis slicer, Cube queried, Execution execution, List<OlapElement> fields,
            boolean extendedContext, int maxRows, int firstRow) {
    }

    /** The rows behind the cell. */
    DrillThroughRows rows(Ask ask);

    /** How many rows lie behind the cell; -1 when that cannot be told. */
    int count(Ask ask);

    /** The statement the family reads the rows with, for those who look at it; {@code null} when it has none. */
    String statement(Ask ask);
}
