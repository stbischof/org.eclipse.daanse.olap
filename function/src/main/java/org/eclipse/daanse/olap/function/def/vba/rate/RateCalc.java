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
package org.eclipse.daanse.olap.function.def.vba.rate;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;
import org.eclipse.daanse.olap.function.def.vba.fv.FVCalc;

public class RateCalc extends AbstractNestedDoubleCalc {

    private static final double LOWEST_RATE = -1.0;
    private static final int SEARCH_STEPS = 100;

    protected RateCalc(Type type, DoubleCalc nPerCalc, DoubleCalc pmtCalc, DoubleCalc pvCalc, DoubleCalc fvCalc,
            BooleanCalc typeCalc, DoubleCalc guessCalc) {
        super(type, nPerCalc, pmtCalc, pvCalc, fvCalc, typeCalc, guessCalc);
    }

    @Override
    public Double evaluateInternal(Evaluator evaluator) {
        Double nPer = getChildCalc(0, DoubleCalc.class).evaluate(evaluator);
        Double pmt = getChildCalc(1, DoubleCalc.class).evaluate(evaluator);
        Double pv = getChildCalc(2, DoubleCalc.class).evaluate(evaluator);
        Double fv = getChildCalc(3, DoubleCalc.class).evaluate(evaluator);
        Boolean type = getChildCalc(4, BooleanCalc.class).evaluate(evaluator);
        Double guess = getChildCalc(5, DoubleCalc.class).evaluate(evaluator);

        if (nPer == null || pmt == null || pv == null || fv == null || type == null || guess == null) {
            // A NULL operand yields NULL; guard before unboxing.
            return null;
        }

        return rate(nPer, pmt, pv, fv, type, guess);
    }

    public static double rate(
            double nPer, // specifies the number of payment periods
            double pmt, // payment per period of annuity
            double pv, // the present value of the annuity (0 if a loan)
            double fv, // the future value of the annuity ($ if savings)
            boolean due,
            double guess)
        {
            if (nPer <= 0) {
                throw new InvalidArgumentException(
                    "number of payment periods must be larger than 0");
            }

            double low = guess;
            double high = guess;
            double atLow = endValueGap(low, nPer, pmt, pv, fv, due);
            double atHigh = atLow;
            double step = 0.1;
            for (int widening = 0; widening < SEARCH_STEPS && atLow * atHigh > 0; widening++) {
                double nextLow = Math.max(low - step, LOWEST_RATE);
                double nextHigh = high + step;
                double atNextLow = endValueGap(nextLow, nPer, pmt, pv, fv, due);
                double atNextHigh = endValueGap(nextHigh, nPer, pmt, pv, fv, due);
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
                throw new InvalidArgumentException(
                    "Rate found no interest rate that settles this annuity");
            }

            for (int narrowing = 0; narrowing < SEARCH_STEPS && (high - low) > 1.0e-15; narrowing++) {
                double middle = (low + high) / 2;
                double atMiddle = endValueGap(middle, nPer, pmt, pv, fv, due);
                if (atLow * atMiddle <= 0) {
                    high = middle;
                } else {
                    low = middle;
                    atLow = atMiddle;
                }
            }
            return (low + high) / 2;
        }

    private static double endValueGap(double rate, double nPer, double pmt, double pv, double fv, boolean due) {
        return FVCalc.fV(rate, nPer, pmt, pv, due) - fv;
    }

}
