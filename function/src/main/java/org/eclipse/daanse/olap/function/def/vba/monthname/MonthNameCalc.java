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
package org.eclipse.daanse.olap.function.def.vba.monthname;

import java.time.Month;
import java.time.format.TextStyle;
import java.util.Locale;

import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.function.def.vba.VbaDates;

/** The name of a month in the language of the connection; a number outside 1..12 is an error cell. */
public class MonthNameCalc extends AbstractNestedStringCalc {

    protected MonthNameCalc(Type type, final IntegerCalc monthCalc, final BooleanCalc abbreviateCalc) {
        super(type, monthCalc, abbreviateCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        Integer month = getChildCalc(0, IntegerCalc.class).evaluate(evaluator);
        Boolean abbreviate = getChildCalc(1, BooleanCalc.class).evaluate(evaluator);
        if (month == null || abbreviate == null) {
            return null;
        }
        return monthName(month, abbreviate, VbaDates.locale(evaluator));
    }

    public static String monthName(int month, boolean abbreviate, Locale locale) {
        if (month < 1 || month > 12) {
            throw new DaanseEvaluationException("MonthName: the month must be 1 .. 12, not " + month);
        }
        return Month.of(month).getDisplayName(abbreviate ? TextStyle.SHORT : TextStyle.FULL, locale);
    }
}
