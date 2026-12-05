/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

import java.util.List;

/**
 * One axis of a result as it was read: its name and ordinal and its positions, for example
 * {@code view.axis(1).name()} is {@code "ROWS"} and the slicer has ordinal {@code -1} and the name {@code "SLICER"}.
 *
 * @param name      COLUMNS, ROWS, PAGES, CHAPTERS, SECTIONS, AXIS(n) or SLICER
 * @param ordinal   0 for COLUMNS and upwards, -1 for the slicer
 * @param positions the positions in the order of the axis
 */
public record AxisView(String name, int ordinal, List<PositionView> positions) {

    public AxisView {
        positions = List.copyOf(positions);
    }

    public int size() {
        return positions.size();
    }

    public PositionView position(int index) {
        return positions.get(index);
    }

    /**
     * @return the names of the positions, a tuple joined by {@code " / "}
     */
    public List<String> names() {
        return positions.stream().map(PositionView::names).toList();
    }

    /**
     * @return the unique names of the positions, a tuple joined by {@code " / "}
     */
    public List<String> uniqueNames() {
        return positions.stream().map(PositionView::uniqueNames).toList();
    }

    /**
     * @return the unique names of the hierarchies of the first position, empty on an empty axis
     */
    public List<String> hierarchies() {
        return positions.isEmpty() ? List.of()
                : positions.get(0).members().stream().map(MemberView::hierarchyUniqueName).toList();
    }

    /**
     * @return all members of all positions, in order
     */
    public List<MemberView> members() {
        return positions.stream().flatMap(p -> p.members().stream()).toList();
    }
}
