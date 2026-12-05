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
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The position of a cell on each axis, in the order of the axis ordinals (COLUMNS first), for example
 * {@code Coord.of(0, 1)} is the first column of the second row.
 *
 * @param positions one position per axis
 */
public record Coord(List<Integer> positions) {

    public Coord {
        positions = List.copyOf(positions);
    }

    /**
     * @return the coordinate with these positions, one per axis
     */
    public static Coord of(int... positions) {
        return new Coord(IntStream.of(positions).boxed().toList());
    }

    /**
     * @return the position on the axis of this ordinal
     */
    public int on(int axisOrdinal) {
        return positions.get(axisOrdinal);
    }

    /**
     * @return the number of axes this coordinate spans
     */
    public int size() {
        return positions.size();
    }

    int[] toArray() {
        return positions.stream().mapToInt(Integer::intValue).toArray();
    }

    @Override
    public String toString() {
        return positions.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    boolean fitsInto(int[] sizes) {
        return size() == sizes.length && IntStream.range(0, sizes.length).allMatch(i -> on(i) >= 0 && on(i) < sizes[i]);
    }
}
