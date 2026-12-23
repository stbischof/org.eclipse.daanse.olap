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
package org.eclipse.daanse.olap.function.def.vba.irr;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;

public class IRRCalc extends AbstractNestedDoubleCalc {

    private static final double LOWEST_RATE = -1.0 + 1.0e-9;
    private static final int SEARCH_STEPS = 200;

    protected IRRCalc(Type type, Calc<?> valueArray, DoubleCalc guess) {
        super(type, valueArray, guess);
    }

    @Override
    public Double evaluateInternal(Evaluator evaluator) {
        Double[] valueArray = (Double[]) getChildCalc(0).evaluate(evaluator);
        Double guess = getChildCalc(1, DoubleCalc.class).evaluate(evaluator);

        if (valueArray == null || guess == null) {
            // A NULL operand yields NULL; guard before unboxing.
            return null;
        }

        return irr(valueArray, guess);
    }

    public static double irr(Double[] valueArray, double guess) {
        if (valueArray.length < 2) {
            throw new InvalidArgumentException("IRR needs more than one cash flow");
        }
        if (!hasAPaymentAndAReceipt(valueArray)) {
            throw new InvalidArgumentException("IRR needs both a payment and a receipt");
        }

        double low = guess;
        double high = guess;
        double atLow = presentValueAt(valueArray, low);
        double atHigh = atLow;
        double step = 0.1;
        for (int widening = 0; widening < SEARCH_STEPS && atLow * atHigh > 0; widening++) {
            double nextLow = Math.max(low - step, LOWEST_RATE);
            double nextHigh = high + step;
            double atNextLow = presentValueAt(valueArray, nextLow);
            double atNextHigh = presentValueAt(valueArray, nextHigh);
            if (Double.isFinite(atNextLow)) {
                low = nextLow;
                atLow = atNextLow;
            }
            if (Double.isFinite(atNextHigh)) {
                high = nextHigh;
                atHigh = atNextHigh;
            }
            step *= 1.5;
        }
        if (atLow * atHigh > 0) {
            throw new InvalidArgumentException("IRR found no rate at which these cash flows are worth nothing");
        }

        for (int narrowing = 0; narrowing < SEARCH_STEPS && (high - low) > 1.0e-15; narrowing++) {
            double middle = (low + high) / 2;
            double atMiddle = presentValueAt(valueArray, middle);
            if (atLow * atMiddle <= 0) {
                high = middle;
            } else {
                low = middle;
                atLow = atMiddle;
            }
        }
        return (low + high) / 2;
    }

    private static boolean hasAPaymentAndAReceipt(Double[] valueArray) {
        boolean payment = false;
        boolean receipt = false;
        for (Double value : valueArray) {
            payment = payment || value < 0;
            receipt = receipt || value > 0;
        }
        return payment && receipt;
    }

    private static double presentValueAt(Double[] valueArray, double rate) {
        double presentValue = 0;
        for (int index = 0; index < valueArray.length; index++) {
            presentValue += valueArray[index] / Math.pow(1.0 + rate, index);
        }
        return presentValue;
    }
}
