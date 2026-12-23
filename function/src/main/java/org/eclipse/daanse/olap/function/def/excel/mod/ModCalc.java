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
package org.eclipse.daanse.olap.function.def.excel.mod;

import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;

public class ModCalc extends AbstractNestedDoubleCalc {

    protected ModCalc(Type type, Calc<?> calc0, Calc<?> calc1) {
        super(type, calc0, calc1);
    }

    @Override
    public Double evaluateInternal(Evaluator evaluator) {
        Object first = getChildCalc(0, Calc.class).evaluate(evaluator);
        Object second = getChildCalc(1, Calc.class).evaluate(evaluator);
        if (NullSemantics.isNull(first) || NullSemantics.isNull(second)) {
            return null;   // NULL in, NULL out
        }
        if (!(first instanceof Number n) || !(second instanceof Number d)) {
            throw new DaanseEvaluationException("Invalid parameter. Mod function takes numbers, not " + (first instanceof Number ? second : first));
        }
        if (d.doubleValue() == 0) {
            throw new DaanseEvaluationException("Mod: the divisor must not be nought");
        }
        // mod(n, d) = n - d * int(n / d), with INT rounding towards minus infinity, in doubles: an int cast
        // overflowed for a quotient beyond 2^31 (Mod(1e10, 3) came out wrong)
        return n.doubleValue() - d.doubleValue() * Math.floor(n.doubleValue() / d.doubleValue());
    }

    /** INT of VBA: rounded towards minus infinity. Kept for the callers of the old name. */
    public static int intNative(double dv) {
        return (int) Math.floor(dv);
    }
}
