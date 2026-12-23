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
package org.eclipse.daanse.olap.function.def.vba.str;

import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;

public class StrCalc extends AbstractNestedStringCalc {

    protected StrCalc(Type type, Calc<?> doubleCalc) {
        super(type, doubleCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        Object number = getChildCalc(0, Calc.class).evaluate(evaluator);
        if (NullSemantics.isNull(number)) {
            return null;   // NULL in, NULL out
        }
        if (!(number instanceof Number num)) {
            throw new DaanseEvaluationException("Invalid parameter. number parameter " + number + " of Str function must be of type number");
        }
        // a whole number is written without .0. VBA puts a blank where the minus would stand; Analysis Services does
        // not: Len(Str(12)) is 2 and Len(Str(-12)) 3 on both public servers
        double d = num.doubleValue();
        boolean whole = d == Math.rint(d) && Math.abs(d) < 1e15;   // a long holds it exactly
        return whole ? String.valueOf((long) d) : num.toString();
    }
}
