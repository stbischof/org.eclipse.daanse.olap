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

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The outcome of comparing a result with expectations, cell by cell, without throwing: counts, details and a
 * matrix with ✓ (passed), ✗ (failed) and · (not checked), for example
 * {@code ResultComparator.compare(view, grid(row(value(10), empty()))).failed()}.
 */
public final class ComparisonReport {

    /**
     * How one expectation on one cell turned out, for example {@code Verdict.FAILED}.
     */
    public enum Verdict {
        PASSED, FAILED, SKIPPED
    }

    /**
     * One expectation on one cell and how it turned out, for example
     * {@code new CellOutcome(Coord.of(0, 1), "[Store=Jena, Measures=Amount] (axes 0,1)", FAILED, "EMPTY", "20")}.
     *
     * @param coord    the cell
     * @param where    the cell named by its members and coordinates
     * @param verdict  passed, failed or skipped
     * @param expected what was expected
     * @param actual   what the cell holds
     */
    public record CellOutcome(Coord coord, String where, Verdict verdict, String expected, String actual) {
    }

    private final ResultView view;
    private final List<CellOutcome> cells;
    private final List<String> otherFailures;

    ComparisonReport(ResultView view, List<CellOutcome> cells, List<String> otherFailures) {
        this.view = view;
        this.cells = List.copyOf(cells);
        this.otherFailures = List.copyOf(otherFailures);
    }

    /**
     * @return every expectation on a cell and how it turned out, in the order they were checked
     */
    public List<CellOutcome> cells() {
        return cells;
    }

    /**
     * @return the failed checks that are not about one cell: axes, slicer, run time, addresses, grid size
     */
    public List<String> otherFailures() {
        return otherFailures;
    }

    public int passed() {
        return count(Verdict.PASSED);
    }

    public int failed() {
        return count(Verdict.FAILED);
    }

    public int skipped() {
        return count(Verdict.SKIPPED);
    }

    private int count(Verdict verdict) {
        return (int) cells.stream().filter(c -> c.verdict() == verdict).count();
    }

    /**
     * @return the cells with at least one failed expectation
     */
    public Set<Coord> failedCells() {
        return cells.stream().filter(c -> c.verdict() == Verdict.FAILED).map(CellOutcome::coord)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * @return the cells with at least one passed or failed expectation
     */
    public Set<Coord> checkedCells() {
        return cells.stream().filter(c -> c.verdict() != Verdict.SKIPPED).map(CellOutcome::coord)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public boolean isSuccessful() {
        return failed() == 0 && otherFailures.isEmpty();
    }

    /**
     * @return one line: how many checked cells failed and how many other checks failed
     */
    public String summary() {
        String summary = "MDX result: " + failedCells().size() + " of " + checkedCells().size()
                + " checked cells failed";
        if (!otherFailures.isEmpty()) {
            summary += ", " + otherFailures.size() + " other check" + (otherFailures.size() == 1 ? "" : "s")
                    + " failed";
        }
        return summary;
    }

    /**
     * @return the result as matrices with the checked cells marked, empty when the query gave no result
     */
    public String matrix() {
        if (view == null) {
            return "";
        }
        Map<Coord, Matrix.Mark> marks = new LinkedHashMap<>();
        for (CellOutcome outcome : cells) {
            Matrix.Mark before = marks.get(outcome.coord());
            if (before == null || rank(outcome.verdict()) > rank(before.verdict())) {
                marks.put(outcome.coord(), new Matrix.Mark(outcome.verdict(), outcome.expected()));
            }
        }
        return Matrix.render(view, marks);
    }

    private static int rank(Verdict verdict) {
        return switch (verdict) {
        case SKIPPED -> 0;
        case PASSED -> 1;
        case FAILED -> 2;
        };
    }

    /**
     * @return one line per failed cell expectation and per other failed check
     */
    public String details() {
        StringBuilder out = new StringBuilder();
        for (CellOutcome outcome : cells) {
            if (outcome.verdict() == Verdict.FAILED) {
                out.append(outcome.where()).append("  expected ").append(outcome.expected()).append(", actual ")
                        .append(outcome.actual()).append('\n');
            }
        }
        otherFailures.forEach(failure -> out.append(failure).append('\n'));
        return out.toString();
    }

    @Override
    public String toString() {
        return summary() + " (" + passed() + " passed, " + failed() + " failed, " + skipped() + " skipped)\n"
                + matrix() + details();
    }
}
