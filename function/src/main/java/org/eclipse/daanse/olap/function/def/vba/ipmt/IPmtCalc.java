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
package org.eclipse.daanse.olap.function.def.vba.ipmt;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;
import org.eclipse.daanse.olap.function.def.vba.fv.FVCalc;
import org.eclipse.daanse.olap.function.def.vba.pmt.PmtCalc;

public class IPmtCalc extends AbstractNestedDoubleCalc {
    protected IPmtCalc(Type type, DoubleCalc rateCalc, DoubleCalc perCalc, DoubleCalc nPerCalc, DoubleCalc pvCalc, DoubleCalc fvCalc,
            BooleanCalc dueCalc) {
        super(type, rateCalc, perCalc, nPerCalc, pvCalc, fvCalc,
                dueCalc);
    }

    @Override
    public Double evaluateInternal(Evaluator evaluator) {
        Double rate = getChildCalc(0, DoubleCalc.class).evaluate(evaluator);
        Double per = getChildCalc(1, DoubleCalc.class).evaluate(evaluator);
        Double nPer = getChildCalc(2, DoubleCalc.class).evaluate(evaluator);
        Double pv = getChildCalc(3, DoubleCalc.class).evaluate(evaluator);
        Double fv = getChildCalc(4, DoubleCalc.class).evaluate(evaluator);
        Boolean due = getChildCalc(5, BooleanCalc.class).evaluate(evaluator);

        if (rate == null || per == null || nPer == null || pv == null || fv == null || due == null) {
            // A NULL operand yields NULL; guard before unboxing.
            return null;
        }
        if (per < 1 || per > nPer) {
            throw new InvalidArgumentException(
                "IPmt needs a period between 1 and the number of payment periods");
        }

        return iPmt(rate, per, nPer, pv, fv, due);
    }

    public static double iPmt(
            double rate,
            double per,
            double nPer,
            double pv,
            double fv,
            boolean due)
        {
            double payment = PmtCalc.pmt(rate, nPer, pv, fv, due);
            if (due) {
                if (per == 1) {
                    return 0.0;
                }
                return FVCalc.fV(rate, per - 1, payment, pv, true) * rate / (1 + rate);
            }
            return FVCalc.fV(rate, per - 1, payment, pv, false) * rate;
        }
}
