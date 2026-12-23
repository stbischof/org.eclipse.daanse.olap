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
package org.eclipse.daanse.olap.function.def.vba.datepart;

import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.calc.DateTimeCalc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedIntegerCalc;
import org.eclipse.daanse.olap.function.def.vba.VbaDates;
import org.eclipse.daanse.olap.function.def.vba.dateadd.Interval;

/**
 * DatePart(interval, date[, firstDayOfWeek[, firstWeekOfYear]]): the part of the date; the week settings
 * shape w and ww. An empty operand gives an empty cell.
 */
public class DatePartCalc extends AbstractNestedIntegerCalc {

    protected DatePartCalc(Type type, StringCalc stringCalc, DateTimeCalc dateTimeCalc,
            IntegerCalc firstDayOfWeek, IntegerCalc firstWeekOfYear) {
        super(type, stringCalc, dateTimeCalc, firstDayOfWeek, firstWeekOfYear);
    }

    @Override
    public Integer evaluateInternal(Evaluator evaluator) {
        String intervalName = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        LocalDateTime dateTime = getChildCalc(1, DateTimeCalc.class).evaluate(evaluator);
        Integer firstDayOfWeek = getChildCalc(2, IntegerCalc.class).evaluate(evaluator);
        Integer firstWeekOfYear = getChildCalc(3, IntegerCalc.class).evaluate(evaluator);
        if (intervalName == null || dateTime == null || firstDayOfWeek == null || firstWeekOfYear == null) {
            return null;
        }
        Interval interval = Interval.parse(intervalName, "DatePart");
        return interval.part(dateTime, VbaDates.firstDayOfWeek(firstDayOfWeek, evaluator, "DatePart"),
                VbaDates.minimalDaysInFirstWeek(firstWeekOfYear, evaluator, "DatePart"));
    }
}
