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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A block of cells: the measures, grouped by some levels, over the facts a filter lets through.
 * A hierarchy that is neither grouped nor filtered is aggregated over entirely.
 *
 * @param groupBy at most one level per hierarchy; a cell comes back for each combination of their
 *                members that has facts
 */
public record CellQuery(CubeRef cube, List<MeasureRef> measures, List<LevelRef> groupBy, CellFilter filter) {

    public CellQuery {
        measures = List.copyOf(measures);
        groupBy = List.copyOf(groupBy);
        // one level per hierarchy: two levels of one hierarchy would group a member by itself and its
        // ancestor, which no cell is (said in the Javadoc, refused here)
        Set<HierarchyRef> seen = new HashSet<>();
        for (LevelRef level : groupBy) {
            if (!seen.add(level.hierarchy())) {
                throw new IllegalArgumentException("A cell query groups by one level per hierarchy, "
                        + "[" + level.hierarchy().dimension() + "].[" + level.hierarchy().hierarchy() + "] is named twice");
            }
        }
    }
}
