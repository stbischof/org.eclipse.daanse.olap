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
package org.eclipse.daanse.olap.function.def.vba.replace;

import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;

public class ReplaceCalc extends AbstractNestedStringCalc {
    protected ReplaceCalc(Type type, final StringCalc expressionCalc, final StringCalc findCalc,
            final StringCalc replaceCalc, final IntegerCalc startCalc, final IntegerCalc countCalc,
            final IntegerCalc compareCalc) {
        super(type, expressionCalc, findCalc, replaceCalc, startCalc, countCalc, compareCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        String expression = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        String find = getChildCalc(1, StringCalc.class).evaluate(evaluator);
        String replace = getChildCalc(2, StringCalc.class).evaluate(evaluator);
        Integer start = getChildCalc(3, IntegerCalc.class).evaluate(evaluator);
        Integer count = getChildCalc(4, IntegerCalc.class).evaluate(evaluator);
        Integer compare = getChildCalc(5, IntegerCalc.class).evaluate(evaluator);
        if (expression == null || find == null || replace == null || start == null || count == null) {
            return null;   // NULL in, NULL out
        }
        return replace(expression, find, replace, start, count, compare == null ? 0 : compare);
    }

    /**
     * VBA: the text from the start on, with up to count occurrences (all for -1) replaced from the left,
     * not overlapping; an empty search text or a count of nought leaves the text; a start behind the end is
     * the empty text; compare = 1 finds without case. The former code kept the prefix before the start.
     */
    public static String replace(String expression, String find, String repl, int start, int count) {
        return replace(expression, find, repl, start, count, 0);
    }

    public static String replace(String expression, String find, String repl, int start, int count, int compare) {
        if (start < 1) {
            throw new DaanseEvaluationException("Replace: the start must be positive, it is " + start);
        }
        if (start - 1 >= expression.length()) {
            return "";
        }
        final String s = expression.substring(start - 1);
        if (find.isEmpty() || count == 0) {
            return s;
        }
        final boolean ignoreCase = compare == 1;
        final String haystack = ignoreCase ? s.toLowerCase() : s;
        final String needle = ignoreCase ? find.toLowerCase() : find;
        final StringBuilder out = new StringBuilder(s.length());
        int pos = 0;
        int replaced = 0;
        for (;;) {
            int idx = haystack.indexOf(needle, pos);
            if (idx < 0 || (count > 0 && replaced == count)) {
                break;
            }
            out.append(s, pos, idx).append(repl);
            pos = idx + find.length();
            replaced++;
        }
        out.append(s, pos, s.length());
        return out.toString();
    }
}
