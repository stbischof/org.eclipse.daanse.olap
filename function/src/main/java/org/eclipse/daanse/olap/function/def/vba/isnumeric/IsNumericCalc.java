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
package org.eclipse.daanse.olap.function.def.vba.isnumeric;


import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedBooleanCalc;
import org.eclipse.daanse.olap.function.def.vba.VbaDates;
import org.eclipse.daanse.olap.function.def.vba.VbaNumbers;

public class IsNumericCalc extends AbstractNestedBooleanCalc {

    protected IsNumericCalc(Type type, final Calc<?> varNameCalc) {
        super(type, varNameCalc);
    }

    /**
     * Whether the value reads as a number by VBA's rule, as Analysis Services answers: a number, a truth
     * value and an empty value are; a text is when it names a number in the signs of the connection's locale
     * (VbaNumbers), so IsNumeric("12") is true.
     */
    @Override
    public Boolean evaluateInternal(Evaluator evaluator) {
        Object expression = getChildCalc(0, Calc.class).evaluate(evaluator);
        if (expression == null || expression instanceof Number || expression instanceof Boolean) {
            return true;
        }
        return expression instanceof CharSequence text
                && VbaNumbers.read(text.toString(), VbaDates.locale(evaluator)).isPresent();
    }

}
