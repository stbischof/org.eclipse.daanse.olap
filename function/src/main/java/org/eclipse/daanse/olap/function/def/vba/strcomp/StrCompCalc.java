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
package org.eclipse.daanse.olap.function.def.vba.strcomp;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedIntegerCalc;
import org.eclipse.daanse.olap.function.def.vba.instr.InStrCalc;

public class StrCompCalc extends AbstractNestedIntegerCalc {

    protected StrCompCalc(Type type, final StringCalc string1Calc, final StringCalc string2Calc, final IntegerCalc compareCalc) {
        super(type, string1Calc, string2Calc,compareCalc);
    }

    @Override
    public Integer evaluateInternal(Evaluator evaluator) {
        String string1 = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        String string2 = getChildCalc(1, StringCalc.class).evaluate(evaluator);
        Integer compare = getChildCalc(2, IntegerCalc.class).evaluate(evaluator);
        if (string1 == null || string2 == null) {
            return null;   // NULL in, NULL out
        }
        return strComp(string1, string2,
                compare == null ? InStrCalc.USE_COMPARE_OPTION : compare);
    }

    /** VBA: -1, 0 or 1 -- the sign, not the distance compareTo gives; compare = 1 compares without case. */
    /**
     * The order of the two texts: binary (0) by their signs, otherwise without case -- text (1, 2) and a call that names
     * no mode (-1), which Analysis Services compares as text: StrComp("a", "A") is 0 and StrComp("a", "B") -1 there,
     * StrComp("a", "A", 0) 1. VBA compares binary without a mode.
     */
    public static int strComp(String string1, String string2, int compare) {
        int order = compare == 0 ? string1.compareTo(string2) : string1.compareToIgnoreCase(string2);
        return Integer.signum(order);
    }
}
