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
 * Where to find cells in a result: by members, by row and column names, by positions or by the cell ordinal,
 * for example {@code ResultAssertions.tuple(on("Store", "Berlin"), on("Measures", "Amount"))} or
 * {@code ResultAssertions.rowColumn(1, 0)}.
 */
@FunctionalInterface
public interface CellAddress {

    /**
     * @return the coordinates this address names in the view, or why it names none
     */
    Located locate(ResultView view);

    /**
     * @return the address of the one cell these members name, whatever axes they stand on
     */
    static CellAddress members(MemberRef... members) {
        List<MemberRef> refs = List.of(members);
        return view -> view.select(refs);
    }

    /**
     * The coordinates an address names, or the reason it names none, for example
     * {@code Located.problem("no row Paris")}.
     *
     * @param coords  the coordinates, in reading order
     * @param problem why there is no coordinate, null when there are some
     */
    record Located(List<Coord> coords, String problem) {

        public Located {
            coords = List.copyOf(coords);
        }

        public static Located at(List<Coord> coords) {
            return new Located(coords, null);
        }

        public static Located problem(String problem) {
            return new Located(List.of(), problem);
        }

        public boolean isFound() {
            return problem == null;
        }
    }
}
