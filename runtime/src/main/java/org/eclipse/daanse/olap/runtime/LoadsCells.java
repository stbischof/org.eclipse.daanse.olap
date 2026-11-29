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

import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/**
 * A cell source that loads the cells a pass booked by itself, into its own cache, and then tells them as
 * {@link KnownCells}. The reader hands it every booked cell at once instead of grouping them into {@code
 * CellQuery}s: a relational source batches, rolls up and reads segments by its own rules, and the cells it is
 * asked for are the members the engine evaluated, not references.
 */
public interface LoadsCells extends KnownCells {

    /** One cell the engine asked for and the reader did not know. */
    record CellAsk(RuntimeMeasure measure, List<RuntimeMember> coordinate, List<List<List<RuntimeMember>>> lists) {
    }

    /**
     * Loads the cells into the source's own cache, so that {@link #known} tells each of them afterwards; a cell it
     * still does not tell is empty. Gives up when the query is cancelled or runs out of time.
     */
    void load(List<CellAsk> asks, QueryContext context);
}
