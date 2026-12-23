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
package org.eclipse.daanse.olap.function.def.vba.instr;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedIntegerCalc;
import org.eclipse.daanse.olap.common.ExecutionConfig;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;

public class InStrCalc extends AbstractNestedIntegerCalc {
    protected InStrCalc(Type type, final IntegerCalc startCalc, final StringCalc stringCheckCalc, final StringCalc stringMatchCalc, final IntegerCalc compareCalc) {
        super(type, startCalc, stringCheckCalc, stringMatchCalc, compareCalc);
    }

    @Override
    public Integer evaluateInternal(Evaluator evaluator) {
        Integer start = getChildCalc(0, IntegerCalc.class).evaluate(evaluator);
        String stringCheck = getChildCalc(1, StringCalc.class).evaluate(evaluator);
        String stringMatch = getChildCalc(2, StringCalc.class).evaluate(evaluator);
        Integer compare = getChildCalc(3, IntegerCalc.class).evaluate(evaluator);
        if (start == null || stringCheck == null || stringMatch == null) {
            return null;   // NULL in, NULL out
        }
        return inStr(start, stringCheck, stringMatch, compare == null ? USE_COMPARE_OPTION : compare);
    }

    /**
     * VBA: the one-based position of the first hit at or after the start; no hit is nought, an empty search
     * text answers the start. compare = 1 compares text without case, whatever the switch
     * caseSensitiveMdxInstr says; compare = 0 is the binary compare, case-sensitive only with that switch on.
     */
    /** The mode of a call that names none: VBA's vbUseCompareOption, text comparison in Analysis Services. */
    public static final int USE_COMPARE_OPTION = -1;

    public static int inStr(int start, String stringCheck, String stringMatch, int compare) {
        if (start == 0 || start < -1) {
            throw new DaanseEvaluationException("InStr: start must be -1 or a location in the string to start, it is " + start);
        }
        // binary (0) compares the signs, text (1, 2) without case; without a mode given (VBA's vbUseCompareOption, -1)
        // Analysis Services compares as text: InStr("Jena", "E") is 2, InStr(1, "Jena", "E", 0) is 0. The switch
        // caseSensitiveMdxInstr makes that default binary and leaves an explicit mode alone
        boolean ignoreCase = compare == 1 || compare == 2 || compare == USE_COMPARE_OPTION
                && !ExecutionConfig.current().caseSensitiveMdxInstr();
        String check = ignoreCase ? stringCheck.toLowerCase() : stringCheck;
        String match = ignoreCase ? stringMatch.toLowerCase() : stringMatch;
        if (start == -1) {
            return check.indexOf(match) + 1;
        }
        if (check.isEmpty() || start - 1 > check.length()) {
            return 0;   // VBA: a zero-length text answers nought, before the empty-search rule
        }
        return match.isEmpty() ? start : check.indexOf(match, start - 1) + 1;
    }
}
