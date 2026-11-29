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

/**
 * Cells a cell source can tell at once, without a fetch. A source that keeps its own cache ({@code
 * ProviderCapabilities.managesOwnCellCache}) implements it next to {@code CellSource}, and the reader asks it
 * before it books a cell: a warm query then takes one pass, as it does over a relational source that reads
 * its registered segments synchronously. The members are the runtime's own, not references: only a source
 * that runs beside the engine can answer at once.
 */
public interface KnownCells {

    /** The answer for a cell that is known to be empty. */
    Object EMPTY = new Object() {
        @Override
        public String toString() {
            return "KnownCells.EMPTY";
        }
    };

    /**
     * The value of a cell as far as the source knows it now.
     *
     * @param cube       the cube the query reads
     * @param measure    the stored measure of the cell
     * @param coordinate the members of the cell, measure left out
     * @param lists      the member lists the cell is aggregated over, or {@code null} for a plain cell
     * @return the value, {@link #EMPTY} for a cell known to be empty, {@code null} for a cell the source would
     *         have to fetch
     */
    Object known(RuntimeCube cube, RuntimeMeasure measure, List<RuntimeMember> coordinate,
            List<List<List<RuntimeMember>>> lists);
}
