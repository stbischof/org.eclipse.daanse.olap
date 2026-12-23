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
package org.eclipse.daanse.olap.function.def.vba.cbool;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedBooleanCalc;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;

public class CBoolCalc extends AbstractNestedBooleanCalc {

    protected CBoolCalc(Type type, Calc<?> doubleCalc) {
        super(type, doubleCalc);
    }

    @Override
    public Boolean evaluateInternal(Evaluator evaluator) {
        Object expression = getChildCalc(0, Calc.class).evaluate(evaluator);
        if (expression == null) {
            return null;
        }
        if (expression == NotLoaded.INSTANCE) {
            // the marker of the dirty evaluation pass, whose results are discarded
            return Boolean.FALSE;
        }
        if (expression instanceof Boolean bool) {
            return bool;
        }
        if (expression instanceof Number number) {
            return number.doubleValue() != 0;
        }
        return truthValueOf(String.valueOf(expression));
    }

    private static Boolean truthValueOf(String text) {
        if (Boolean.TRUE.toString().equalsIgnoreCase(text)) {
            return Boolean.TRUE;
        }
        if (Boolean.FALSE.toString().equalsIgnoreCase(text)) {
            return Boolean.FALSE;
        }
        try {
            return Double.parseDouble(text) != 0;
        } catch (NumberFormatException e) {
            throw new InvalidArgumentException("CBool reads no truth value from '" + text + "'");
        }
    }

}
