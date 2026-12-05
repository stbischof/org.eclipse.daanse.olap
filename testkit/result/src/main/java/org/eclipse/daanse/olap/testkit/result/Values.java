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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Objects;

/**
 * Comparing and showing cell values, numbers by their value, for example {@code Values.same(10, 10.0)} is true.
 */
final class Values {

    private Values() {
    }

    static boolean same(Object expected, Object actual) {
        if (expected instanceof Number e && actual instanceof Number a) {
            BigDecimal left = decimal(e);
            BigDecimal right = decimal(a);
            if (left == null || right == null) {
                return Double.compare(e.doubleValue(), a.doubleValue()) == 0;
            }
            return left.compareTo(right) == 0;
        }
        return Objects.equals(expected, actual);
    }

    static boolean sameNumberOrNumericText(Object expected, Object actual) {
        if (same(expected, actual)) {
            return true;
        }
        BigDecimal left = expected instanceof Number n ? decimal(n) : parse(expected);
        BigDecimal right = actual instanceof Number n ? decimal(n) : parse(actual);
        return left != null && right != null && left.compareTo(right) == 0;
    }

    static boolean closeTo(Object actual, double expected, double tolerance) {
        return actual instanceof Number n && Math.abs(n.doubleValue() - expected) <= tolerance;
    }

    private static BigDecimal parse(Object value) {
        if (value instanceof String text) {
            try {
                return new BigDecimal(text.strip());
            } catch (NumberFormatException notANumber) {
                return null;
            }
        }
        return null;
    }

    private static BigDecimal decimal(Number number) {
        if (number instanceof BigDecimal d) {
            return d;
        }
        if (number instanceof BigInteger i) {
            return new BigDecimal(i);
        }
        if (number instanceof Double || number instanceof Float) {
            double d = number.doubleValue();
            return Double.isFinite(d) ? BigDecimal.valueOf(d) : null;
        }
        return BigDecimal.valueOf(number.longValue());
    }

    static String show(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String text) {
            return "\"" + text + "\"";
        }
        return String.valueOf(value);
    }

    static String showTyped(Object value) {
        return value == null ? "null" : show(value) + " (" + value.getClass().getSimpleName() + ")";
    }
}
