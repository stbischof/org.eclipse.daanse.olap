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
package org.eclipse.daanse.olap.provider.api.spi;

import java.util.List;

/** Where the rows behind a cell come from. */
public interface DrillThroughSource {

    /**
     * The facts of one cell.
     *
     * @param cell    the address of the cell: its filter names one member per hierarchy that is not
     *                at the All member
     * @param returns MDX text naming what to return; empty for the default of the source
     * @param maxRows the upper bound, {@code 0} for none
     */
    Rows rows(CellQuery cell, List<String> returns, int maxRows, QueryContext context);

    /** How many facts a cell has, when the source can tell without reading them; {@code -1} otherwise. */
    default long count(CellQuery cell, QueryContext context) {
        return -1;
    }

    /** Rows read forward once. */
    interface Rows extends AutoCloseable {

        List<String> columns();

        boolean next();

        /** The value of the current row in the column with the zero-based index. */
        Object value(int column);

        @Override
        void close();
    }
}
