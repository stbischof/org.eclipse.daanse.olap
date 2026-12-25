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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.assertj.core.api.AbstractAssert;
import org.eclipse.daanse.olap.key.CellKey;

/**
 * Says what a body serves at one place, and prints the whole body as a grid of
 * place, value and type when it does not, for example
 * {@code assertThatBody(body).servesAt(cell(1), 20)}.
 */
public class SegmentBodyAssert extends AbstractAssert<SegmentBodyAssert, SegmentBody> {

    SegmentBodyAssert(SegmentBody actual) {
        super(actual, SegmentBodyAssert.class);
    }

    /** The body serves this value at this place. */
    public SegmentBodyAssert servesAt(CellKey place, Object expectedValue) {
        isNotNull();
        Object served = actual.getValueMap().get(place);
        if (!Objects.equals(served, expectedValue)) {
            failWithMessage("%s", report(place, describe(expectedValue), describe(served)));
        }
        return this;
    }

    /** The body serves nothing at this place: the cell is empty. */
    public SegmentBodyAssert servesNothingAt(CellKey place) {
        isNotNull();
        Object served = actual.getValueMap().get(place);
        if (served != null) {
            failWithMessage("%s", report(place, "no value", describe(served)));
        }
        return this;
    }

    /** The body counts exactly this many populated cells. */
    public SegmentBodyAssert hasPopulatedCellCount(int expected) {
        isNotNull();
        if (actual.cellCount() != expected) {
            failWithMessage("%s", report(null, expected + " populated cell(s)",
                    actual.cellCount() + " populated cell(s)"));
        }
        return this;
    }

    /** The body walks exactly this many cells, whatever it counts. */
    public SegmentBodyAssert servesCellCount(int expected) {
        isNotNull();
        int walked = actual.getValueMap().entrySet().size();
        if (walked != expected) {
            failWithMessage("%s", report(null, expected + " walked cell(s)", walked + " walked cell(s)"));
        }
        return this;
    }

    private String report(CellKey place, String expected, String found) {
        StringBuilder text = new StringBuilder();
        if (place != null) {
            text.append("at place ").append(place).append(System.lineSeparator());
        }
        text.append("expected: ").append(expected).append(System.lineSeparator());
        text.append(" but was: ").append(found).append(System.lineSeparator());
        text.append(String.format("  %-16s %-16s %s%n", "place", "value", "type"));
        for (String line : grid()) {
            text.append(line);
        }
        return text.toString();
    }

    private List<String> grid() {
        List<String> lines = new ArrayList<>();
        for (Map.Entry<CellKey, Object> entry : actual.getValueMap().entrySet()) {
            lines.add(String.format("  %-16s %-16s %s%n", entry.getKey(), entry.getValue(),
                    entry.getValue() == null ? "-" : entry.getValue().getClass().getSimpleName()));
        }
        if (lines.isEmpty()) {
            lines.add(String.format("  %s%n", "(no populated cell)"));
        }
        return lines;
    }

    private static String describe(Object value) {
        return value == null ? "no value" : value + " (" + value.getClass().getSimpleName() + ")";
    }
}
