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

import java.util.function.Consumer;

import org.eclipse.daanse.olap.testkit.result.ComparisonReport.CellOutcome;
import org.eclipse.daanse.olap.testkit.result.ComparisonReport.Verdict;

/**
 * Checks on one cell: value, emptiness, error, text, formatted value, format string, colors and cell properties;
 * a failure names the cell by its members and coordinates and shows expectation and actual, for example
 * {@code assertThatMdx(run).cell(on("Store", "Berlin"), on("Measures", "Amount")).hasValue(10).isFormattedAs("10.00")}.
 */
public final class CellAssert {

    private final Checks checks;
    private final CellView cell;

    CellAssert(Checks checks, CellView cell) {
        this.checks = checks;
        this.cell = cell;
    }

    /**
     * Fails unless the cell holds everything the expectation names.
     */
    public CellAssert matches(CellExpectation expectation) {
        if (cell != null) {
            checks.cell(Expectations.outcome(checks.view, cell, expectation));
        }
        return this;
    }

    /**
     * Fails unless the raw value is this one; numbers compare by their value, null means an empty cell.
     */
    public CellAssert hasValue(Object expected) {
        return matches(Expect.value(expected));
    }

    public CellAssert hasNumber(double expected) {
        return matches(Expect.number(expected));
    }

    public CellAssert hasNumberCloseTo(double expected, double tolerance) {
        return matches(Expect.closeTo(expected, tolerance));
    }

    public CellAssert hasText(String expected) {
        return matches(Expect.text(expected));
    }

    public CellAssert hasTextContaining(String part) {
        return matches(CellExpectation.none().textContaining(part));
    }

    public CellAssert hasTextMatching(String regex) {
        return matches(CellExpectation.none().textMatching(regex));
    }

    /**
     * Fails unless the cell is NULL; a cell with the empty text is not empty.
     */
    public CellAssert isEmpty() {
        return matches(Expect.empty());
    }

    public CellAssert isNotEmpty() {
        return matches(Expect.notEmpty());
    }

    public CellAssert isError() {
        return matches(Expect.error());
    }

    public CellAssert hasErrorContaining(String part) {
        return matches(Expect.errorContaining(part));
    }

    public CellAssert isFormattedAs(String expected) {
        return matches(Expect.formatted(expected));
    }

    public CellAssert hasFormatString(String expected) {
        return matches(Expect.formatString(expected));
    }

    /**
     * Fails unless the cell property FORE_COLOR is this color, given as number or as text of a number.
     */
    public CellAssert hasForeColor(Object expected) {
        return matches(CellExpectation.none().foreColor(expected));
    }

    public CellAssert hasBackColor(Object expected) {
        return matches(CellExpectation.none().backColor(expected));
    }

    public CellAssert hasFontFlags(int expected) {
        return matches(CellExpectation.none().fontFlags(expected));
    }

    /**
     * Fails unless the cell property has this value; numbers compare by their value.
     */
    public CellAssert hasProperty(String name, Object expected) {
        return matches(Expect.property(name, expected));
    }

    public CellAssert hasValueOfType(Class<?> type) {
        return matches(CellExpectation.none().valueOfType(type));
    }

    /**
     * Fails when the check throws an assertion error; the message of that error becomes the actual text.
     */
    public CellAssert satisfies(Consumer<CellView> check) {
        if (cell == null) {
            return this;
        }
        String where = checks.view.describe(cell.coord());
        try {
            check.accept(cell);
            checks.cell(new CellOutcome(cell.coord(), where, Verdict.PASSED, "satisfies the check", cell.describe()));
        } catch (AssertionError failed) {
            checks.cell(new CellOutcome(cell.coord(), where, Verdict.FAILED, "satisfies the check",
                    failed.getMessage() + "; " + cell.describe()));
        }
        return this;
    }

    /**
     * @return the cell as it was read, null when no cell was found
     */
    public CellView actual() {
        return cell;
    }
}
