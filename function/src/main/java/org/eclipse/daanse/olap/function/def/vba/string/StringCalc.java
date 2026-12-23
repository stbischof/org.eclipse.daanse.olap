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
package org.eclipse.daanse.olap.function.def.vba.string;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import java.util.Arrays;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;

public class StringCalc extends AbstractNestedStringCalc {

    protected StringCalc(Type type, final IntegerCalc numberCalc, final Calc<?> characterCalc) {
        super(type, numberCalc, characterCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        Integer number = getChildCalc(0, IntegerCalc.class).evaluate(evaluator);
        Object character = getChildCalc(1, Calc.class).evaluate(evaluator);
        if (number == null || character == null) {
            return null;   // NULL in, NULL out
        }
        if (number < 0) {
            throw new DaanseEvaluationException("String: the number must not be negative, it is " + number);
        }
        // SSAS reads a number as its text and takes the first character: String(3, 32) = "333", String(8, -5) =
        // "--------" (both public servers); VBA would read a character code
        String text = character instanceof Number code && code.doubleValue() == Math.rint(code.doubleValue())
                && !Double.isInfinite(code.doubleValue()) ? Long.toString(code.longValue()) : character.toString();
        char c = text.isEmpty() ? 0 : text.charAt(0);
        return string(number, c);
    }

    public static String string(int number, char character) {
        if (character == 0) {
            return "";
        }
        final char[] chars = new char[number];
        Arrays.fill(chars, character);
        return new String(chars);
    }
}
