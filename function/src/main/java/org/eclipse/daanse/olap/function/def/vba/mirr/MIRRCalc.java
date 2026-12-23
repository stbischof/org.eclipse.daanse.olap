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
package org.eclipse.daanse.olap.function.def.vba.mirr;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;

public class MIRRCalc extends AbstractNestedDoubleCalc {

    protected MIRRCalc(Type type, final Calc<?> valueArrayCalc, final DoubleCalc financeRateCalc, final DoubleCalc reinvestRateCalc) {
        super(type, valueArrayCalc, financeRateCalc, reinvestRateCalc);
    }

    @Override
    public Double evaluateInternal(Evaluator evaluator) {
        Double[] valueArray = (Double[]) getChildCalc(0).evaluate(evaluator);
        Double financeRate = getChildCalc(1, DoubleCalc.class).evaluate(evaluator);
        Double reinvestRate = getChildCalc(2, DoubleCalc.class).evaluate(evaluator);

        if (valueArray == null || financeRate == null || reinvestRate == null) {
            // A NULL operand yields NULL; guard before unboxing.
            return null;
        }
        return mirr(valueArray, financeRate, reinvestRate);
    }

    public static double mirr(
            Double[] valueArray,
            Double financeRate,
            Double reinvestRate)
        {
            if (valueArray.length < 2) {
                throw new InvalidArgumentException("MIRR needs more than one cash flow");
            }

            double periods = valueArray.length - 1.0;
            double reinvested = 0.0;
            double financed = 0.0;
            for (int index = 0; index < valueArray.length; index++) {
                if (valueArray[index] > 0) {
                    reinvested += valueArray[index] / Math.pow(1.0 + reinvestRate, index);
                } else if (valueArray[index] < 0) {
                    financed += valueArray[index] / Math.pow(1.0 + financeRate, index);
                }
            }
            if (reinvested == 0.0 || financed == 0.0) {
                throw new InvalidArgumentException("MIRR needs both a payment and a receipt");
            }

            double ratio = reinvested * Math.pow(1 + reinvestRate, periods) / -financed;

            return Math.pow(ratio, 1.0 / periods) - 1.0;
        }

}
