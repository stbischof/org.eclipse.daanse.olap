/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.testkit.world;

import java.math.BigDecimal;
import java.util.List;

import org.eclipse.daanse.olap.testkit.result.AxisView;
import org.eclipse.daanse.olap.testkit.result.MemberView;
import org.opentest4j.AssertionFailedError;

/** How the asserts write names and values, as in {@code Texts.value(15.0)} giving {@code 15}. */
final class Texts {

    private Texts() {
    }

    /** A whole number without its decimals, an empty value as the empty text. */
    static String value(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Double || value instanceof Float || value instanceof BigDecimal) {
            BigDecimal decimal = new BigDecimal(value.toString()).stripTrailingZeros();
            return decimal.scale() <= 0 ? decimal.toPlainString() : value.toString();
        }
        return String.valueOf(value);
    }

    /** Each position of the axis as the unique names of its members joined by a comma. */
    static List<String> uniqueNames(AxisView axis) {
        return axis.positions().stream()
                .map(p -> String.join(", ", p.members().stream().map(MemberView::uniqueName).toList())).toList();
    }

    /** Fails with both sides, one per line, and hands them to the IDE for its diff. */
    static AssertionFailedError mismatch(String what, List<?> expected, List<?> actual) {
        String e = lines(expected);
        String a = lines(actual);
        return new AssertionFailedError(what + "\nexpected:\n" + e + "actual:\n" + a, e, a);
    }

    private static String lines(List<?> values) {
        StringBuilder out = new StringBuilder();
        values.forEach(v -> out.append("  ").append(v instanceof String s ? s : value(v)).append('\n'));
        return out.toString();
    }
}
