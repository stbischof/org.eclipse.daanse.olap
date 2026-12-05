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
import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.testkit.result.ComparisonReport.CellOutcome;
import org.eclipse.daanse.olap.testkit.result.ComparisonReport.Verdict;
import org.eclipse.daanse.olap.testkit.result.Expect.Row;

/**
 * Checks on a group of cells (all cells, a row, a column, a slice or a page), for every, no or any cell, for
 * example {@code assertThatMdx(run).row("Berlin").hasValues(10, 20)} or
 * {@code assertThatMdx(run).allCells().areNotErrors()}.
 */
public final class CellsAssert {

    enum Quantifier {
        EVERY, NO, ANY
    }

    private final Checks checks;
    private final String label;
    private final List<CellView> cells;
    private final Quantifier quantifier;

    CellsAssert(Checks checks, String label, List<CellView> cells, Quantifier quantifier) {
        this.checks = checks;
        this.label = label;
        this.cells = cells == null ? null : List.copyOf(cells);
        this.quantifier = quantifier;
    }

    /**
     * Fails unless the cells hold exactly these raw values in reading order (COLUMNS fastest); numbers compare by
     * their value, null means an empty cell, a {@link CellExpectation} is checked as it is.
     */
    public CellsAssert hasValues(Object... expected) {
        if (cells == null) {
            return this;
        }
        List<CellOutcome> outcomes = new ArrayList<>();
        List<String> others = new ArrayList<>();
        for (int i = 0; i < Math.min(expected.length, cells.size()); i++) {
            CellExpectation expectation = expected[i] instanceof CellExpectation e ? e : Expect.value(expected[i]);
            outcomes.add(Expectations.outcome(checks.view, cells.get(i), expectation));
        }
        List<Object> actual = cells.stream().map(c -> c.isError() ? "#ERR" : c.value()).toList();
        if (expected.length != cells.size()) {
            others.add(label + ": expected " + expected.length + " cells " + Arrays.asList(expected) + " but has "
                    + cells.size() + " " + actual);
        }
        checks.report(new ComparisonReport(checks.view, outcomes, others), Arrays.asList(expected), actual);
        return this;
    }

    /**
     * Fails unless the cells, which must lie on one page, hold these rows, rows down and columns across.
     */
    public CellsAssert rows(Row... rows) {
        if (cells == null || cells.isEmpty()) {
            return this;
        }
        List<Integer> page = higherPositions(cells.get(0));
        boolean onePage = cells.stream().allMatch(c -> higherPositions(c).equals(page))
                && cells.size() == columnsTimesRows();
        if (!onePage) {
            checks.other(label + ": rows(..) needs the cells of one whole page, these are " + cells.size()
                    + " cells", null, null);
            return this;
        }
        checks.report(ResultComparator.compare(checks.view, Expectations.grid(List.of(rows)).onPage(page)));
        return this;
    }

    private int columnsTimesRows() {
        int[] sizes = checks.view.sizes();
        return (sizes.length > 0 ? sizes[0] : 1) * (sizes.length > 1 ? sizes[1] : 1);
    }

    private static List<Integer> higherPositions(CellView cell) {
        List<Integer> positions = cell.coord().positions();
        return positions.size() <= 2 ? List.of() : positions.subList(2, positions.size());
    }

    /**
     * Fails unless every cell, no cell or any cell (as the group was asked for) holds what the expectation names.
     */
    public CellsAssert match(CellExpectation expectation) {
        if (cells == null) {
            return this;
        }
        List<CellOutcome> outcomes = new ArrayList<>();
        List<String> others = new ArrayList<>();
        for (CellView cell : cells) {
            CellOutcome outcome = Expectations.outcome(checks.view, cell, expectation);
            switch (quantifier) {
            case EVERY -> outcomes.add(outcome);
            case NO -> outcomes.add(inverted(outcome, expectation));
            case ANY -> {
                if (outcome.verdict() == Verdict.PASSED) {
                    outcomes.add(outcome);
                }
            }
            }
        }
        if (quantifier == Quantifier.ANY && outcomes.isEmpty()) {
            others.add(label + ": expected any cell to be " + expectation.describe() + ", none of " + cells.size()
                    + " is: " + cells.stream().map(CellView::shortText).toList());
        }
        checks.report(new ComparisonReport(checks.view, outcomes, others));
        return this;
    }

    private static CellOutcome inverted(CellOutcome outcome, CellExpectation expectation) {
        Verdict verdict = switch (outcome.verdict()) {
        case PASSED -> Verdict.FAILED;
        case FAILED -> Verdict.PASSED;
        case SKIPPED -> Verdict.SKIPPED;
        };
        return new CellOutcome(outcome.coord(), outcome.where(), verdict, "not " + expectation.describe(),
                outcome.actual());
    }

    public CellsAssert isEmpty() {
        return match(Expect.empty());
    }

    public CellsAssert isNotEmpty() {
        return match(Expect.notEmpty());
    }

    public CellsAssert isError() {
        return match(Expect.error());
    }

    public CellsAssert hasValue(Object expected) {
        return match(Expect.value(expected));
    }

    /**
     * Fails if any of the cells is an error cell, whatever the group was asked for.
     */
    public CellsAssert areNotErrors() {
        return new CellsAssert(checks, label, cells, Quantifier.EVERY)
                .match(Expect.matching(c -> !c.isError(), "not ERROR"));
    }

    /**
     * @return the cells as they were read, null when no cells were found
     */
    public List<CellView> actual() {
        return cells;
    }
}
