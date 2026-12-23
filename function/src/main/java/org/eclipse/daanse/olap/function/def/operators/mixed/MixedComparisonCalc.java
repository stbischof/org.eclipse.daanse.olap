/*
 * Copyright (c) 2024 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.function.def.operators.mixed;

import java.time.LocalDateTime;
import java.util.function.IntPredicate;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedBooleanCalc;

/**
 * Compares two values by the order of their kinds: numbers first, then texts; within one kind by value. Two
 * dates compare in time.
 */
public class MixedComparisonCalc extends AbstractNestedBooleanCalc {

    private final IntPredicate holds;

    MixedComparisonCalc(Type type, Calc<?> calc0, Calc<?> calc1, IntPredicate holds) {
        super(type, calc0, calc1);
        this.holds = holds;
    }

    @Override
    public Boolean evaluateInternal(Evaluator evaluator) {
        Object v0 = getChildCalc(0, Calc.class).evaluate(evaluator);
        Object v1 = getChildCalc(1, Calc.class).evaluate(evaluator);
        // an empty cell is the empty value of the other side's kind: nought beside a number, "" beside a text
        Object a = NullSemantics.isNull(v0) ? emptyLike(v1) : v0;
        Object b = NullSemantics.isNull(v1) ? emptyLike(a) : v1;
        return holds.test(compare(a, b));
    }

    static int compare(Object a, Object b) {
        if (a instanceof LocalDateTime x && b instanceof LocalDateTime y) {
            return x.compareTo(y);
        }
        if (a instanceof Number x && b instanceof Number y) {
            return Double.compare(x.doubleValue(), y.doubleValue());
        }
        if (a instanceof Number) {
            return -1;
        }
        if (b instanceof Number) {
            return 1;
        }
        // ordinal, case-sensitive, as the text operators
        return String.valueOf(a).compareTo(String.valueOf(b));
    }

    private static Object emptyLike(Object other) {
        return other instanceof String ? "" : (Object) 0.0;
    }
}
