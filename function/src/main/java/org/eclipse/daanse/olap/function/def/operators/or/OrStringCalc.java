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

package org.eclipse.daanse.olap.function.def.operators.or;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;

public class OrStringCalc extends AbstractNestedStringCalc {

    protected OrStringCalc(Type type, final Calc<?> calc0, final Calc<?> calc1) {
        super(type, calc0, calc1);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        final Object s0 = getChildCalc(0, Calc.class).evaluate(evaluator);
        final Object s1 = getChildCalc(1, Calc.class).evaluate(evaluator);
        // a NULL operand is the empty text, two NULL operands are NULL -- never the text "null"
        if (s0 == null && s1 == null) {
            return null;
        }
        return text(s0) + text(s1);
    }

    /** A value as text: a whole number without .0, NULL as the empty text. */
    private static String text(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Number number && !(value instanceof Integer || value instanceof Long)) {
            double d = number.doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e15) {
                return String.valueOf((long) d);
            }
        }
        return value.toString();
    }
}
