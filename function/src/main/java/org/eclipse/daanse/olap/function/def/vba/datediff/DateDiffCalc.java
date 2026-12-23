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
package org.eclipse.daanse.olap.function.def.vba.datediff;

import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.calc.DateTimeCalc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedLongCalc;
import org.eclipse.daanse.olap.function.def.vba.VbaDates;
import org.eclipse.daanse.olap.function.def.vba.dateadd.Interval;

/**
 * DateDiff(interval, date1, date2[, firstDayOfWeek[, firstWeekOfYear]]): the interval boundaries crossed
 * from date1 to date2, positive when date2 is later (VBA). The first day of the week matters for ww; the
 * first week of the year is accepted and checked. An empty operand gives an empty cell.
 */
public class DateDiffCalc extends AbstractNestedLongCalc {

    protected DateDiffCalc(Type type, StringCalc stringCalc, DateTimeCalc dateTimeCalc1, DateTimeCalc dateTimeCalc2,
            IntegerCalc firstDayOfWeek, IntegerCalc firstWeekOfYear) {
        super(type, stringCalc, dateTimeCalc1, dateTimeCalc2, firstDayOfWeek, firstWeekOfYear);
    }

    @Override
    public Long evaluateInternal(Evaluator evaluator) {
        String intervalName = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        LocalDateTime from = getChildCalc(1, DateTimeCalc.class).evaluate(evaluator);
        LocalDateTime to = getChildCalc(2, DateTimeCalc.class).evaluate(evaluator);
        Integer firstDayOfWeek = getChildCalc(3, IntegerCalc.class).evaluate(evaluator);
        Integer firstWeekOfYear = getChildCalc(4, IntegerCalc.class).evaluate(evaluator);
        if (intervalName == null || from == null || to == null || firstDayOfWeek == null || firstWeekOfYear == null) {
            return null;
        }
        Interval interval = Interval.parse(intervalName, "DateDiff");
        VbaDates.minimalDaysInFirstWeek(firstWeekOfYear, evaluator, "DateDiff");
        return interval.diff(from, to, VbaDates.firstDayOfWeek(firstDayOfWeek, evaluator, "DateDiff"));
    }
}
