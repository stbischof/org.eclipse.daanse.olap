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
package org.eclipse.daanse.olap.function.def.vba.left;

import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;

public class LeftCalc extends AbstractNestedStringCalc {

    protected LeftCalc(Type type, final StringCalc strCalc, final IntegerCalc lengthCalc) {
        super(type, strCalc, lengthCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        String string = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        Integer length = getChildCalc(1, IntegerCalc.class).evaluate(evaluator);
        if (string == null || length == null) {
            return null;   // NULL in, NULL out
        }
        if (length < 0) {
            throw new DaanseEvaluationException("Left: the length must not be negative, it is " + length);
        }
        return length >= string.length() ? string : string.substring(0, length);
    }
}
