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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.spi;

import java.util.Map;

import org.assertj.core.api.AbstractAssert;

/**
 * Says whether a header still answers a cell after a flush, and prints the
 * cell against every excluded region when it does not, for example
 * {@code assertThatHeader(header).excludesTheCell(coordinates("year", 2023))}.
 */
public class SegmentHeaderAssert extends AbstractAssert<SegmentHeaderAssert, SegmentHeader> {

    SegmentHeaderAssert(SegmentHeader actual) {
        super(actual, SegmentHeaderAssert.class);
    }

    /** The cell lies inside one of the excluded regions and is no longer answered. */
    public SegmentHeaderAssert excludesTheCell(Map<String, Comparable> coordinates) {
        isNotNull();
        if (!actual.isCellExcluded(coordinates)) {
            failWithMessage("%s", report("the cell lies inside one of the excluded regions",
                    "no excluded region contains it", coordinates));
        }
        return this;
    }

    /** The cell lies outside every excluded region and is still answered. */
    public SegmentHeaderAssert servesTheCell(Map<String, Comparable> coordinates) {
        isNotNull();
        if (actual.isCellExcluded(coordinates)) {
            failWithMessage("%s", report("the cell lies outside every excluded region",
                    "an excluded region contains it", coordinates));
        }
        return this;
    }

    /** The header carries exactly this many excluded regions. */
    public SegmentHeaderAssert hasExcludedRegionCount(int expected) {
        isNotNull();
        int found = actual.getExcludedRegions().size();
        if (found != expected) {
            failWithMessage("%s", report(expected + " excluded region(s)", found + " excluded region(s)", Map.of()));
        }
        return this;
    }

    private String report(String expected, String actualState, Map<String, Comparable> coordinates) {
        StringBuilder text = new StringBuilder();
        text.append("expected: ").append(expected).append(System.lineSeparator());
        text.append(" but was: ").append(actualState).append(System.lineSeparator());
        if (!coordinates.isEmpty()) {
            text.append(row("cell", describeCoordinates(coordinates)));
        }
        int number = 1;
        for (SegmentRegion region : actual.getExcludedRegions()) {
            text.append(row("region " + number++, describeRegion(region)));
        }
        if (actual.getExcludedRegions().isEmpty()) {
            text.append(row("regions", "none"));
        }
        text.append(row("axes", describeAxes()));
        return text.toString();
    }

    private String describeAxes() {
        StringBuilder axes = new StringBuilder();
        for (SegmentColumn column : actual.getConstrainedColumns()) {
            if (axes.length() > 0) {
                axes.append(", ");
            }
            axes.append(describeColumn(column));
        }
        return axes.toString();
    }

    private static String describeCoordinates(Map<String, Comparable> coordinates) {
        StringBuilder text = new StringBuilder();
        coordinates.forEach((column, value) -> {
            if (text.length() > 0) {
                text.append(", ");
            }
            text.append(column).append("=").append(value);
        });
        return text.toString();
    }

    private static String describeRegion(SegmentRegion region) {
        StringBuilder text = new StringBuilder();
        for (SegmentColumn column : region.columns()) {
            if (text.length() > 0) {
                text.append(" and ");
            }
            text.append(describeColumn(column));
        }
        return text.toString();
    }

    private static String describeColumn(SegmentColumn column) {
        return column.getColumnExpression() + "="
                + (column.getValues() == null ? "any value" : column.getValues().toString());
    }

    private static String row(String label, String value) {
        return String.format("  %-12s %s%n", label, value);
    }
}
