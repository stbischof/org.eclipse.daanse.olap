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
package org.eclipse.daanse.olap.function.def.vba.cint;

import java.util.OptionalDouble;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedIntegerCalc;
import org.eclipse.daanse.olap.function.def.vba.VbaDates;
import org.eclipse.daanse.olap.function.def.vba.VbaNumbers;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;

public class CIntCalc extends AbstractNestedIntegerCalc {

    private final String functionName;

    protected CIntCalc(Type type, Calc<?> calc) {
        this(type, calc, "CInt");
    }

    /** As CInt, in the name of {@code functionName}: CLng rounds and reads alike (a VBA Long has 32 bits too). */
    protected CIntCalc(Type type, Calc<?> calc, String functionName) {
        super(type, calc);
        this.functionName = functionName;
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
        return roundedToWholeNumber(expression, functionName, evaluator);
    }

    /**
     * The value rounded to the nearest whole number, a half going to the even neighbour, refused in the name
     * of the calling function when it spells no number or no whole number can hold it.
     */
    public static int roundedToWholeNumber(Object expression, String functionName, Evaluator evaluator) {
        double rounded = Math.rint(numberOf(expression, functionName, evaluator));
        if (!Double.isFinite(rounded) || rounded < Integer.MIN_VALUE || rounded > Integer.MAX_VALUE) {
            throw new InvalidArgumentException(functionName + " has no whole number for " + expression);
        }
        return (int) rounded;
    }

    /**
     * A number as it is; a text by VBA's rule in the signs of the connection's locale (VbaNumbers), as
     * Analysis Services reads CLng("1,234") as 1234.
     */
    private static double numberOf(Object expression, String functionName, Evaluator evaluator) {
        if (expression instanceof Number number) {
            return number.doubleValue();
        }
        String text = String.valueOf(expression);
        OptionalDouble number = VbaNumbers.read(text, VbaDates.locale(evaluator));
        if (number.isEmpty()) {
            throw new InvalidArgumentException(functionName + " reads no number from '" + text + "'");
        }
        return number.getAsDouble();
    }

}
