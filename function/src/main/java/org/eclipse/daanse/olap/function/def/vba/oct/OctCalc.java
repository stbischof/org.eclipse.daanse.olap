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
package org.eclipse.daanse.olap.function.def.vba.oct;

import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;

public class OctCalc extends AbstractNestedStringCalc {

    protected OctCalc(Type type, Calc<?> doubleCalc) {
        super(type, doubleCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        Object number = getChildCalc(0, Calc.class).evaluate(evaluator);
        if (NullSemantics.isNull(number)) {
            return null;   // NULL in, NULL out
        }
        if (!(number instanceof Number num)) {
            throw new DaanseEvaluationException("Invalid parameter. number parameter " + number + " of Oct function must be of type number");
        }
        double d = num.doubleValue();
        if (d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
            // an error cell, not a silent cut to 32 bits
            throw new DaanseEvaluationException("Invalid parameter. Oct: the number is outside the integer range: " + number);
        }
        return Integer.toOctalString(num.intValue());
    }
}
