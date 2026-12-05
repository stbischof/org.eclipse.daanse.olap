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

import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.Result;

/**
 * Entry point for checks on MDX results and the addresses of cells, to import statically, for example
 * {@code assertThatMdx(MdxRun.on(connection).mdx(mdx).execute()).cell(on("Store", "Berlin"), on("Measures", "Amount")).hasValue(10)}.
 */
public final class ResultAssertions {

    private ResultAssertions() {
    }

    /**
     * @return the checks on a measured run, which may have failed
     */
    public static ResultAssert assertThatMdx(QueryOutcome outcome) {
        ResultView view = outcome.view().orElse(null);
        return new ResultAssert(outcome, view, Checks.failFast(view));
    }

    /**
     * @return the checks on a result, read at once into a {@link ResultView}
     */
    public static ResultAssert assertThatMdx(Result result) {
        return assertThatMdx(ResultView.of(result));
    }

    /**
     * @return the checks on a cell set, read at once into a {@link ResultView}
     */
    public static ResultAssert assertThatMdx(CellSet cellSet) {
        return assertThatMdx(ResultView.of(cellSet));
    }

    public static ResultAssert assertThatMdx(ResultView view) {
        return new ResultAssert(null, view, Checks.failFast(view));
    }

    /**
     * @return the member of this name, unique name or caption in the hierarchy of this unique name, name or
     *         dimension name
     */
    public static MemberRef on(String hierarchy, String member) {
        return MemberRef.on(hierarchy, member);
    }

    /**
     * @return the cell these members name, whatever axes they stand on
     */
    public static CellAddress tuple(MemberRef... members) {
        return CellAddress.members(members);
    }

    /**
     * @return the cell in this row and column of a result of two axes, both counted from 0
     */
    public static CellAddress rowColumn(int row, int column) {
        return view -> view.axisCount() == 2 ? inside(view, Coord.of(column, row))
                : CellAddress.Located.problem("rowColumn(..) needs 2 axes, the result has " + view.axisNames());
    }

    /**
     * @return the cell at these positions, one per axis in the order of the axis ordinals (COLUMNS first)
     */
    public static CellAddress axes(int... positions) {
        return view -> inside(view, Coord.of(positions));
    }

    /**
     * @return the cell of this ordinal, counted in reading order with COLUMNS fastest
     */
    public static CellAddress ordinal(int cellOrdinal) {
        return view -> cellOrdinal >= 0 && cellOrdinal < view.cells().size()
                ? CellAddress.Located.at(List.of(view.cells().get(cellOrdinal).coord()))
                : CellAddress.Located.problem("no cell of ordinal " + cellOrdinal + ", the result has "
                        + view.cells().size() + " cells");
    }

    private static CellAddress.Located inside(ResultView view, Coord coord) {
        if (!coord.fitsInto(view.sizes())) {
            return CellAddress.Located.problem("no cell at (axes " + coord + "), the axes " + view.axisNames()
                    + " have " + view.axes().stream().map(AxisView::size).toList() + " positions");
        }
        return CellAddress.Located.at(List.of(coord));
    }
}
