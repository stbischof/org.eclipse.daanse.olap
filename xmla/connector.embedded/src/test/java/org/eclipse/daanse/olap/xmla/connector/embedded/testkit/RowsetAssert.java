/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.embedded.testkit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.assertj.core.api.AbstractAssert;

/**
 * Checks on the rows of a Discover answer; a failure shows what was expected and the whole rowset as a table, for
 * example {@code assertThatRows(rowset).hasRowWith("CUBE_NAME", "Sales", "IS_WRITE_ENABLED", false)}.
 */
public final class RowsetAssert extends AbstractAssert<RowsetAssert, Rowset> {

    private RowsetAssert(Rowset actual) {
        super(actual, RowsetAssert.class);
    }

    public static RowsetAssert assertThatRows(Rowset rowset) {
        return new RowsetAssert(rowset);
    }

    public RowsetAssert hasSize(int expected) {
        isNotNull();
        if (actual.size() != expected) {
            failWithMessage("expected %d rows, got %d%n%s", expected, actual.size(), actual.table());
        }
        return this;
    }

    public RowsetAssert isEmpty() {
        return hasSize(0);
    }

    /** Some row carries all these columns with these values, given as column, value, column, value. */
    public RowsetAssert hasRowWith(Object... columnsAndValues) {
        Map<String, Object> wanted = pairs(columnsAndValues);
        if (matching(wanted).isEmpty()) {
            failWithMessage("expected a row with %s%nbut no row has it:%n%s", wanted, actual.table());
        }
        return this;
    }

    /** No row carries all these columns with these values, given as column, value, column, value. */
    public RowsetAssert hasNoRowWith(Object... columnsAndValues) {
        Map<String, Object> unwanted = pairs(columnsAndValues);
        List<Integer> found = matching(unwanted);
        if (!found.isEmpty()) {
            failWithMessage("expected no row with %s%nbut rows %s have it:%n%s", unwanted, found, actual.table());
        }
        return this;
    }

    /** The column holds exactly these values in row order; a row without the column counts as {@code null}. */
    public RowsetAssert hasColumn(String name, Object... expected) {
        isNotNull();
        List<Object> values = actual.column(name);
        boolean same = values.size() == expected.length;
        for (int i = 0; same && i < expected.length; i++) {
            same = XmlaRow.same(expected[i], values.get(i));
        }
        if (!same) {
            failWithMessage("expected column %s to be %s%nbut it is  %s%n%s", name, Arrays.asList(expected), values,
                    actual.table());
        }
        return this;
    }

    /** The one row with these columns and values, for checks of its other columns. */
    public RowAssert row(Object... columnsAndValues) {
        Map<String, Object> wanted = pairs(columnsAndValues);
        List<Integer> found = matching(wanted);
        if (found.size() != 1) {
            failWithMessage("expected exactly one row with %s, found %d%n%s", wanted, found.size(), actual.table());
        }
        return new RowAssert(actual.row(found.get(0)), wanted.toString());
    }

    private List<Integer> matching(Map<String, Object> wanted) {
        isNotNull();
        List<Integer> found = new ArrayList<>();
        for (int i = 0; i < actual.size(); i++) {
            XmlaRow row = actual.row(i);
            if (wanted.entrySet().stream().allMatch(e -> row.shows(e.getKey(), e.getValue()))) {
                found.add(i);
            }
        }
        return found;
    }

    private static Map<String, Object> pairs(Object... columnsAndValues) {
        if (columnsAndValues.length == 0 || columnsAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("columns and values come in pairs: " + Arrays.asList(columnsAndValues));
        }
        Map<String, Object> pairs = new LinkedHashMap<>();
        for (int i = 0; i < columnsAndValues.length; i += 2) {
            pairs.put(String.valueOf(columnsAndValues[i]), columnsAndValues[i + 1]);
        }
        return pairs;
    }

    /**
     * Checks on one row; a failure shows the whole row, for example
     * {@code assertThatRows(actions).row("ACTION_NAME", "Facts").hasTextContaining("CONTENT", "RETURN")}.
     */
    public static final class RowAssert extends AbstractAssert<RowAssert, XmlaRow> {

        private final String chosenBy;

        RowAssert(XmlaRow row, String chosenBy) {
            super(row, RowAssert.class);
            this.chosenBy = chosenBy;
        }

        public RowAssert has(String column, Object expected) {
            if (!actual.shows(column, expected)) {
                failWithMessage("expected %s = %s in the row with %s%nbut it is %s%nrow: %s", column, expected,
                        chosenBy, shown(column), actual.columns());
            }
            return this;
        }

        public RowAssert hasTextContaining(String column, String part) {
            Object value = actual.get(column);
            if (value == null || !value.toString().contains(part)) {
                failWithMessage("expected %s to contain \"%s\" in the row with %s%nbut it is %s%nrow: %s", column,
                        part, chosenBy, shown(column), actual.columns());
            }
            return this;
        }

        /** The row does not send the column at all. */
        public RowAssert lacks(String column) {
            if (actual.has(column)) {
                failWithMessage("expected no %s in the row with %s%nbut it is %s%nrow: %s", column, chosenBy,
                        shown(column), actual.columns());
            }
            return this;
        }

        private String shown(String column) {
            return actual.has(column) ? "\"" + actual.get(column) + "\"" : "absent";
        }
    }
}
