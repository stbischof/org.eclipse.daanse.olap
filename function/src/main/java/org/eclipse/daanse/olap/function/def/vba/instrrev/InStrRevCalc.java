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
package org.eclipse.daanse.olap.function.def.vba.instrrev;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedIntegerCalc;
import org.eclipse.daanse.olap.common.ExecutionConfig;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;

public class InStrRevCalc extends AbstractNestedIntegerCalc {
    protected InStrRevCalc(Type type, final StringCalc stringCheckCalc, final StringCalc stringMatchCalc, final IntegerCalc startCalc, final IntegerCalc compareCalc) {
        super(type, stringCheckCalc, stringMatchCalc, startCalc, compareCalc);
    }

    @Override
    public Integer evaluateInternal(Evaluator evaluator) {
        String stringCheck = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        String stringMatch = getChildCalc(1, StringCalc.class).evaluate(evaluator);
        Integer start = getChildCalc(2, IntegerCalc.class).evaluate(evaluator);
        Integer compare = getChildCalc(3, IntegerCalc.class).evaluate(evaluator);
        if (stringCheck == null || stringMatch == null || start == null) {
            return null;   // NULL in, NULL out
        }
        return inStrRev(stringCheck, stringMatch, start, compare == null ? 0 : compare);
    }

    /**
     * VBA: the position of the last hit that ends by the start (-1: the whole text). compare as in InStr.
     * The former code searched for a hit *beginning* at or before the start, so a hit crossing the start
     * counted, and the two-argument form started at 1 and never found anything but a hit at the very front.
     */
    public static int inStrRev(String stringCheck, String stringMatch, int start, int compare) {
        if (start == 0 || start < -1) {
            throw new DaanseEvaluationException("InStrRev: start must be -1 or a location in the string to start, it is " + start);
        }
        boolean ignoreCase = compare == 1 || !ExecutionConfig.current().caseSensitiveMdxInstr();
        String check = ignoreCase ? stringCheck.toLowerCase() : stringCheck;
        String match = ignoreCase ? stringMatch.toLowerCase() : stringMatch;
        int end = start == -1 ? check.length() : Math.min(start, check.length());
        if (match.isEmpty()) {
            return end;
        }
        int from = end - match.length();
        return from < 0 ? 0 : check.lastIndexOf(match, from) + 1;
    }
}
