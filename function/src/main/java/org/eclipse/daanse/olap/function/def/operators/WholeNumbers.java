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
package org.eclipse.daanse.olap.function.def.operators;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.exception.TypeConversionException;
import org.eclipse.daanse.olap.api.result.NotLoaded;

/**
 * Arithmetic as Analysis Services does it: two whole numbers give a whole number in the wider of their types --
 * {@code 2 * 3} is a Short, {@code [Web Order Count] + 1} an Integer --; a Short past its range becomes an
 * Integer ({@code 30000 * 3}), an Integer past its range a Double ({@code 2147483647 + 1}), a Long past its range a
 * Double. A Double or a decimal on either side gives a Double, as every division does. NULL follows the operator
 * ({@link org.eclipse.daanse.olap.calc.base.NullSemantics}).
 */
public final class WholeNumbers {

    private WholeNumbers() {
    }

    /** The rank of a whole number's type: a Short (or a Byte) 1, an Integer 2, a Long 3; 0 for anything else. */
    static int rank(Object value) {
        if (value instanceof Integer) {
            return 2;
        }
        if (value instanceof Short || value instanceof Byte) {
            return 1;
        }
        return value instanceof Long ? 3 : 0;
    }

    /** An exact whole result in the type of the given rank, widened where it does not fit, past an Integer a Double. */
    static Object of(long exact, int rank) {
        if (rank <= 1 && exact >= Short.MIN_VALUE && exact <= Short.MAX_VALUE) {
            return (short) exact;
        }
        if (rank <= 2 && exact >= Integer.MIN_VALUE && exact <= Integer.MAX_VALUE) {
            return (int) exact;
        }
        return rank == 3 ? (Object) exact : (Object) (double) exact;
    }

    /**
     * A value as a double, as a numeric operand is read: a number by its value, the stand-in of a cell not loaded yet
     * as 0 (that pass is discarded), anything else refused as the cell's error.
     */
    static double toDouble(Evaluator evaluator, Object value) {
        if (value instanceof Double d) {
            return d;
        }
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        if (value == NotLoaded.INSTANCE) {
            return 0.0;
        }
        throw evaluator.newEvalException(null, TypeConversionException.cannotConvert(value, "Double").getMessage());
    }

    /** A numeric operand as it stands: a whole number as it is, anything else as a double. */
    static Object number(Evaluator evaluator, Object value) {
        return rank(value) > 0 ? value : (Object) toDouble(evaluator, value);
    }

    public static Object plus(Evaluator evaluator, Object a, Object b) {
        if (a == null) {
            return b == null ? null : number(evaluator, b);
        }
        if (b == null) {
            return number(evaluator, a);
        }
        final int ra = rank(a);
        final int rb = rank(b);
        if (ra > 0 && rb > 0) {
            try {
                return of(Math.addExact(((Number) a).longValue(), ((Number) b).longValue()), Math.max(ra, rb));
            } catch (ArithmeticException e) {
                return ((Number) a).doubleValue() + ((Number) b).doubleValue();
            }
        }
        return toDouble(evaluator, a) + toDouble(evaluator, b);
    }

    public static Object minus(Evaluator evaluator, Object a, Object b) {
        if (a == null) {
            return b == null ? null : negate(evaluator, b);
        }
        if (b == null) {
            return number(evaluator, a);
        }
        final int ra = rank(a);
        final int rb = rank(b);
        if (ra > 0 && rb > 0) {
            try {
                return of(Math.subtractExact(((Number) a).longValue(), ((Number) b).longValue()), Math.max(ra, rb));
            } catch (ArithmeticException e) {
                return ((Number) a).doubleValue() - ((Number) b).doubleValue();
            }
        }
        return toDouble(evaluator, a) - toDouble(evaluator, b);
    }

    public static Object multiply(Evaluator evaluator, Object a, Object b) {
        if (a == null || b == null) {
            return null;
        }
        final int ra = rank(a);
        final int rb = rank(b);
        if (ra > 0 && rb > 0) {
            try {
                return of(Math.multiplyExact(((Number) a).longValue(), ((Number) b).longValue()), Math.max(ra, rb));
            } catch (ArithmeticException e) {
                return ((Number) a).doubleValue() * ((Number) b).doubleValue();
            }
        }
        return toDouble(evaluator, a) * toDouble(evaluator, b);
    }

    public static Object negate(Evaluator evaluator, Object a) {
        if (a == null) {
            return null;
        }
        final int ra = rank(a);
        if (ra > 0) {
            try {
                return of(Math.negateExact(((Number) a).longValue()), ra);
            } catch (ArithmeticException e) {
                return -((Number) a).doubleValue();
            }
        }
        return -toDouble(evaluator, a);
    }
}
