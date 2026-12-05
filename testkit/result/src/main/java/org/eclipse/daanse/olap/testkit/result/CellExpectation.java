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
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.testkit.result.ComparisonReport.Verdict;

/**
 * What one cell should hold, built from the parts in {@link Expect} and combined by chaining, for example
 * {@code Expect.value(1234.5).formatted("1,234.50").formatString("#,##0.00")}.
 */
public final class CellExpectation {

    private record Part(String text, Predicate<CellView> test, Function<CellView, String> actual) {
    }

    record Evaluation(Verdict verdict, String expected, String actual) {
    }

    private final List<Part> parts;
    private final boolean any;

    private CellExpectation(List<Part> parts, boolean any) {
        this.parts = List.copyOf(parts);
        this.any = any;
    }

    static CellExpectation anyCell() {
        return new CellExpectation(List.of(), true);
    }

    static CellExpectation none() {
        return new CellExpectation(List.of(), false);
    }

    private CellExpectation and(String text, Predicate<CellView> test) {
        return and(text, test, CellView::describe);
    }

    private CellExpectation and(String text, Predicate<CellView> test, Function<CellView, String> actual) {
        List<Part> more = new ArrayList<>(parts);
        more.add(new Part(text, test, actual));
        return new CellExpectation(more, false);
    }

    /**
     * @return also this raw value, numbers by their value ({@code 10}, {@code 10.0} and {@code BigDecimal 10} are
     *         the same); null means an empty cell
     */
    public CellExpectation value(Object expected) {
        if (expected == null) {
            return empty();
        }
        return and(Values.show(expected), c -> c.state() == CellState.VALUE && Values.same(expected, c.value()));
    }

    /**
     * @return also a number of this value, whatever its Java type
     */
    public CellExpectation number(double expected) {
        return and("number " + expected,
                c -> c.state() == CellState.VALUE && c.value() instanceof Number && Values.same(expected, c.value()));
    }

    /**
     * @return also a number no further than the tolerance from the expected one
     */
    public CellExpectation closeTo(double expected, double tolerance) {
        return and(expected + "±" + tolerance,
                c -> c.state() == CellState.VALUE && Values.closeTo(c.value(), expected, tolerance));
    }

    /**
     * @return also an empty (NULL) cell
     */
    public CellExpectation empty() {
        return and("EMPTY", c -> c.state() == CellState.EMPTY);
    }

    /**
     * @return also a cell with a value, which may be 0 or the empty text
     */
    public CellExpectation notEmpty() {
        return and("NOT EMPTY", c -> c.state() == CellState.VALUE);
    }

    /**
     * @return also an error cell
     */
    public CellExpectation error() {
        return and("ERROR", c -> c.state() == CellState.ERROR);
    }

    /**
     * @return also an error cell whose message contains the text
     */
    public CellExpectation errorContaining(String part) {
        return and("ERROR containing \"" + part + "\"",
                c -> c.state() == CellState.ERROR && c.errorText() != null && c.errorText().contains(part));
    }

    /**
     * @return also this text as raw value
     */
    public CellExpectation text(String expected) {
        return and(Values.show(expected), c -> c.state() == CellState.VALUE && expected.equals(c.value()));
    }

    /**
     * @return also a text value that contains the part
     */
    public CellExpectation textContaining(String part) {
        return and("text containing \"" + part + "\"",
                c -> c.state() == CellState.VALUE && c.value() instanceof String s && s.contains(part));
    }

    /**
     * @return also a text value that matches the regular expression as a whole
     */
    public CellExpectation textMatching(String regex) {
        Pattern pattern = Pattern.compile(regex);
        return and("text matching /" + regex + "/", c -> c.state() == CellState.VALUE
                && c.value() instanceof String s && pattern.matcher(s).matches());
    }

    /**
     * @return also this formatted value
     */
    public CellExpectation formatted(String expected) {
        return and("formatted \"" + expected + "\"", c -> expected.equals(c.formattedValue()));
    }

    /**
     * @return also this format string
     */
    public CellExpectation formatString(String expected) {
        return and("format string \"" + expected + "\"", c -> expected.equals(c.formatString()),
                c -> "format string " + Values.show(c.formatString()) + ", " + c.describe());
    }

    /**
     * @return also this cell property as the cell answers it, numbers by their value
     */
    public CellExpectation property(String name, Object expected) {
        return and(name + "=" + Values.show(expected), c -> Values.same(expected, c.property(name)),
                c -> propertyText(c, name));
    }

    /**
     * @return also this foreground color, as a number or the text of a number
     */
    public CellExpectation foreColor(Object expected) {
        return numericProperty("FORE_COLOR", expected);
    }

    /**
     * @return also this background color, as a number or the text of a number
     */
    public CellExpectation backColor(Object expected) {
        return numericProperty("BACK_COLOR", expected);
    }

    /**
     * @return also these font flags (bold 1, italic 2, underline 4, strikeout 8)
     */
    public CellExpectation fontFlags(int expected) {
        return numericProperty("FONT_FLAGS", expected);
    }

    private CellExpectation numericProperty(String name, Object expected) {
        return and(name + "=" + Values.show(expected),
                c -> Values.sameNumberOrNumericText(expected, c.property(name)), c -> propertyText(c, name));
    }

    private static String propertyText(CellView cell, String name) {
        String value = cell.properties().containsKey(name) ? Values.showTyped(cell.property(name))
                : "not answered by the cell";
        return name + "=" + value + ", " + cell.describe();
    }

    /**
     * @return also a raw value of this type
     */
    public CellExpectation valueOfType(Class<?> type) {
        return and("value of type " + type.getSimpleName(), c -> type.isInstance(c.value()));
    }

    /**
     * @return also a cell the predicate accepts, described by the text
     */
    public CellExpectation matching(Predicate<CellView> predicate, String description) {
        return and(description, predicate);
    }

    boolean isAny() {
        return any;
    }

    Evaluation evaluate(CellView cell) {
        if (any) {
            return new Evaluation(Verdict.SKIPPED, describe(), cell.describe());
        }
        List<Part> failing = parts.stream().filter(p -> !p.test().test(cell)).toList();
        if (failing.isEmpty()) {
            return new Evaluation(Verdict.PASSED, describe(), cell.describe());
        }
        String expected = failing.stream().map(Part::text).collect(Collectors.joining(" and "));
        return new Evaluation(Verdict.FAILED, expected, failing.get(0).actual().apply(cell));
    }

    /**
     * @return the expectation as text, parts joined by {@code and}
     */
    public String describe() {
        if (any) {
            return "any";
        }
        return parts.stream().map(Part::text).collect(Collectors.joining(" and "));
    }

    @Override
    public String toString() {
        return describe();
    }
}
