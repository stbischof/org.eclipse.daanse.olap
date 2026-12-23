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
package org.eclipse.daanse.olap.function.def.vba.syd;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;

public class SYDCalc extends AbstractNestedDoubleCalc {

    protected SYDCalc(Type type, final DoubleCalc costCalc, final DoubleCalc salvageCalc, final DoubleCalc lifeCalc, final DoubleCalc periodCalc) {
        super(type, costCalc, salvageCalc, lifeCalc, periodCalc);
    }

    @Override
    public Double evaluateInternal(Evaluator evaluator) {
        Double cost = getChildCalc(0, DoubleCalc.class).evaluate(evaluator);
        Double salvage = getChildCalc(1, DoubleCalc.class).evaluate(evaluator);
        Double life = getChildCalc(2, DoubleCalc.class).evaluate(evaluator);
        Double period = getChildCalc(3, DoubleCalc.class).evaluate(evaluator);

        if (cost == null || salvage == null || life == null || period == null) {
            // A NULL operand yields NULL; guard before unboxing.
            return null;
        }
        if (life <= 0) {
            throw new InvalidArgumentException("SYD needs a life of more than zero periods");
        }
        if (period < 1 || period > life) {
            throw new InvalidArgumentException("SYD needs a period between 1 and the life of the asset");
        }

        return sYD(cost, salvage, life, period);
    }

    public static double sYD(double cost, double salvage, double life, double period) {
        return (cost - salvage) * (life - period + 1) / (life * (life + 1) / 2);
    }

}
