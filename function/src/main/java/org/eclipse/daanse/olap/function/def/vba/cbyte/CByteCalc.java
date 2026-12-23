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
package org.eclipse.daanse.olap.function.def.vba.cbyte;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedIntegerCalc;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;
import org.eclipse.daanse.olap.function.def.vba.cint.CIntCalc;

public class CByteCalc extends AbstractNestedIntegerCalc {

    private static final int LOWEST = 0;
    private static final int HIGHEST = 255;

    protected CByteCalc(Type type, Calc<?> doubleCalc) {
        super(type, doubleCalc);
    }

    @Override
    public Integer evaluateInternal(Evaluator evaluator) {
        Object expression = getChildCalc(0, Calc.class).evaluate(evaluator);
        if (expression == null) {
            return null;
        }
        if (expression == NotLoaded.INSTANCE) {
            // the marker of the dirty evaluation pass, whose results are discarded
            return 0;
        }
        return inTheByteRange(expression, evaluator);
    }

    private static int inTheByteRange(Object expression, Evaluator evaluator) {
        int number = expression instanceof Boolean bool ? truthValueAsNumber(bool)
                : CIntCalc.roundedToWholeNumber(expression, "CByte", evaluator);
        if (number < LOWEST || number > HIGHEST) {
            throw new InvalidArgumentException(
                    "CByte holds only numbers from " + LOWEST + " to " + HIGHEST + ", not " + expression);
        }
        return number;
    }

    private static int truthValueAsNumber(Boolean bool) {
        return Boolean.TRUE.equals(bool) ? -1 : 0;
    }

}
