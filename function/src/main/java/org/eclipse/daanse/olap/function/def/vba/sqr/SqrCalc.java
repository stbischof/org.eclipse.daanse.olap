/*
 * Copyright (c) 2025 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.function.def.vba.sqr;

import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;

public class SqrCalc extends AbstractNestedDoubleCalc {

    protected SqrCalc(Type type, final DoubleCalc numberCalc) {
        super(type, numberCalc);
    }

    @Override
    public Double evaluateInternal(Evaluator evaluator) {
        Double number = getChildCalc(0, DoubleCalc.class).evaluate(evaluator);

        if (number == null) {
            // A NULL operand yields NULL; guard before unboxing.
            return null;
        }
        if (number < 0) {
            // VBA: an error, not NaN (rule 2)
            throw new DaanseEvaluationException("Sqr: the number must not be negative, it is " + number);
        }
        return Math.sqrt(number);
    }

}
