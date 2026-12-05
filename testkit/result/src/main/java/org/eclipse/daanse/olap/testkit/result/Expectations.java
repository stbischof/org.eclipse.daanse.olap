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

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.testkit.result.ComparisonReport.CellOutcome;
import org.eclipse.daanse.olap.testkit.result.Expect.Row;

/**
 * Expectations on many cells: a whole grid or single cells by address, compared by {@link ResultComparator},
 * for example {@code Expect.expect().at("Berlin", "Amount", value(10)).at("Jena", "Amount", empty())}.
 */
public final class Expectations {

    private record Addressed(CellAddress address, CellExpectation expectation) {
    }

    private final List<Row> rows;
    private final List<Integer> page;
    private final List<Addressed> addressed;

    private Expectations(List<Row> rows, List<Integer> page, List<Addressed> addressed) {
        this.rows = rows == null ? null : List.copyOf(rows);
        this.page = List.copyOf(page);
        this.addressed = List.copyOf(addressed);
    }

    static Expectations grid(List<Row> rows) {
        return new Expectations(rows, List.of(), List.of());
    }

    static Expectations cells() {
        return new Expectations(null, List.of(), List.of());
    }

    Expectations onPage(List<Integer> higherAxisPositions) {
        return new Expectations(rows, higherAxisPositions, addressed);
    }

    /**
     * @return these expectations and one more on the cell of this row and column name
     */
    public Expectations at(String row, String column, CellExpectation expectation) {
        return at(view -> view.selectByNames(row, column), expectation);
    }

    /**
     * @return these expectations and one more on the cell of this address
     */
    public Expectations at(CellAddress address, CellExpectation expectation) {
        if (rows != null) {
            throw new IllegalStateException("a grid already covers every cell");
        }
        List<Addressed> more = new ArrayList<>(addressed);
        more.add(new Addressed(address, expectation));
        return new Expectations(null, page, more);
    }

    void evaluate(ResultView view, List<CellOutcome> outcomes, List<String> otherFailures) {
        if (rows != null) {
            evaluateGrid(view, outcomes, otherFailures);
            return;
        }
        for (Addressed entry : addressed) {
            CellAddress.Located located = entry.address().locate(view);
            if (!located.isFound()) {
                otherFailures.add("expected " + entry.expectation().describe() + " at a cell: " + located.problem());
            } else if (located.coords().size() > 1) {
                otherFailures.add("expected " + entry.expectation().describe() + " at one cell, but "
                        + view.ambiguity(located.coords()));
            } else {
                outcomes.add(outcome(view, view.cell(located.coords().get(0)).orElseThrow(), entry.expectation()));
            }
        }
    }

    static CellOutcome outcome(ResultView view, CellView cell, CellExpectation expectation) {
        CellExpectation.Evaluation evaluation = expectation.evaluate(cell);
        return new CellOutcome(cell.coord(), view.describe(cell.coord()), evaluation.verdict(),
                evaluation.expected(), evaluation.actual());
    }

    private void evaluateGrid(ResultView view, List<CellOutcome> outcomes, List<String> otherFailures) {
        int axisCount = view.axisCount();
        if (axisCount - 2 > page.size()) {
            otherFailures.add("a grid covers 2 axes, the result has " + axisCount + " " + view.axisNames()
                    + "; compare one page at a time");
            return;
        }
        int[] sizes = view.sizes();
        int columns = axisCount == 0 ? 1 : sizes[0];
        int resultRows = axisCount < 2 ? 1 : sizes[1];
        int widest = rows.stream().mapToInt(r -> r.cells().size()).max().orElse(0);
        boolean rowsDiffer = rows.size() != resultRows;
        boolean columnsDiffer = rows.stream().anyMatch(r -> r.cells().size() != columns);
        if (rowsDiffer || columnsDiffer) {
            otherFailures.add("grid: expected " + rows.size() + " rows x " + widest + " columns, the result has "
                    + resultRows + " rows x " + columns + " columns (rows " + (axisCount < 2 ? "[]"
                            : view.axes().get(1).names()) + ", columns " + (axisCount == 0 ? "[]"
                                    : view.axes().get(0).names()) + ")");
        }
        for (int r = 0; r < Math.min(rows.size(), resultRows); r++) {
            List<CellExpectation> line = rows.get(r).cells();
            for (int c = 0; c < Math.min(line.size(), columns); c++) {
                outcomes.add(outcome(view, view.cell(coord(c, r, axisCount)).orElseThrow(), line.get(c)));
            }
        }
    }

    private Coord coord(int column, int row, int axisCount) {
        List<Integer> positions = new ArrayList<>();
        if (axisCount > 0) {
            positions.add(column);
        }
        if (axisCount > 1) {
            positions.add(row);
        }
        positions.addAll(page);
        return new Coord(positions);
    }
}
