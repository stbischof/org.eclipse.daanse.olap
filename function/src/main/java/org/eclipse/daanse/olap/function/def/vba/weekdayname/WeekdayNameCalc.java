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
package org.eclipse.daanse.olap.function.def.vba.weekdayname;

import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.Locale;

import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.function.def.vba.VbaDates;

/**
 * The name of a weekday in the language of the connection; the number counts from the first day of the
 * week, and one outside 1..7 is an error cell.
 */
public class WeekdayNameCalc extends AbstractNestedStringCalc {

    protected WeekdayNameCalc(Type type, final IntegerCalc weekdayCalc, final BooleanCalc abbreviateCalc, final IntegerCalc firstDayOfWeekCalc) {
        super(type, weekdayCalc, abbreviateCalc, firstDayOfWeekCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        Integer weekday = getChildCalc(0, IntegerCalc.class).evaluate(evaluator);
        Boolean abbreviate = getChildCalc(1, BooleanCalc.class).evaluate(evaluator);
        Integer firstDayOfWeek = getChildCalc(2, IntegerCalc.class).evaluate(evaluator);
        if (weekday == null || abbreviate == null || firstDayOfWeek == null) {
            return null;
        }
        DayOfWeek first = VbaDates.firstDayOfWeek(firstDayOfWeek, evaluator, "WeekdayName");
        return weekdayName(weekday, abbreviate, first, VbaDates.locale(evaluator));
    }

    public static String weekdayName(int weekday, boolean abbreviate, DayOfWeek first, Locale locale) {
        if (weekday < 1 || weekday > 7) {
            throw new DaanseEvaluationException("WeekdayName: the weekday must be 1 .. 7, not " + weekday);
        }
        DayOfWeek day = first.plus(weekday - 1L);
        return day.getDisplayName(abbreviate ? TextStyle.SHORT : TextStyle.FULL, locale);
    }
}
