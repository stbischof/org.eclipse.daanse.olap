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
import java.util.function.Predicate;

/**
 * The parts of an expectation on cells, to import statically and combine, for example
 * {@code grid(row(value(100), empty()), row(error(), any()))} or
 * {@code expect().at("Berlin", "Amount", value(1234.5).formatted("1,234.50"))}.
 */
public final class Expect {

    private Expect() {
    }

    /**
     * One row of a grid, left to right, for example {@code row(10, empty(), "Nord")}.
     *
     * @param cells the expectation per column
     */
    public record Row(List<CellExpectation> cells) {

        public Row {
            cells = List.copyOf(cells);
        }
    }

    /**
     * @return a row of expectations; a plain value {@code v} stands for {@code value(v)}, null for {@code empty()}
     */
    public static Row row(Object... cells) {
        List<CellExpectation> expectations = new ArrayList<>();
        for (Object cell : cells) {
            expectations.add(cell instanceof CellExpectation e ? e : value(cell));
        }
        return new Row(expectations);
    }

    /**
     * @return the expectation on every cell of a result of at most two axes, rows down and columns across
     */
    public static Expectations grid(Row... rows) {
        return Expectations.grid(List.of(rows));
    }

    /**
     * @return an empty set of expectations on single cells, to fill with {@code at(..)}
     */
    public static Expectations expect() {
        return Expectations.cells();
    }

    public static CellExpectation value(Object expected) {
        return CellExpectation.none().value(expected);
    }

    public static CellExpectation number(double expected) {
        return CellExpectation.none().number(expected);
    }

    public static CellExpectation closeTo(double expected, double tolerance) {
        return CellExpectation.none().closeTo(expected, tolerance);
    }

    public static CellExpectation empty() {
        return CellExpectation.none().empty();
    }

    public static CellExpectation notEmpty() {
        return CellExpectation.none().notEmpty();
    }

    public static CellExpectation error() {
        return CellExpectation.none().error();
    }

    public static CellExpectation errorContaining(String part) {
        return CellExpectation.none().errorContaining(part);
    }

    public static CellExpectation text(String expected) {
        return CellExpectation.none().text(expected);
    }

    public static CellExpectation formatted(String expected) {
        return CellExpectation.none().formatted(expected);
    }

    public static CellExpectation formatString(String expected) {
        return CellExpectation.none().formatString(expected);
    }

    public static CellExpectation property(String name, Object expected) {
        return CellExpectation.none().property(name, expected);
    }

    /**
     * @return no expectation: the cell counts as skipped
     */
    public static CellExpectation any() {
        return CellExpectation.anyCell();
    }

    public static CellExpectation matching(Predicate<CellView> predicate, String description) {
        return CellExpectation.none().matching(predicate, description);
    }
}
