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
package org.eclipse.daanse.olap.function.def.vba.weekday;

import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.calc.DateTimeCalc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedIntegerCalc;
import org.eclipse.daanse.olap.function.def.vba.VbaDates;

/** Weekday(date[, firstDayOfWeek]): 1..7 counted from the first day of the week; Sunday is 1 by default. */
public class WeekdayCalc extends AbstractNestedIntegerCalc {

    protected WeekdayCalc(Type type, DateTimeCalc dateTimeCalc, IntegerCalc firstDayOfWeek) {
        super(type, dateTimeCalc, firstDayOfWeek);
    }

    @Override
    public Integer evaluateInternal(Evaluator evaluator) {
        LocalDateTime dateTime = getChildCalc(0, DateTimeCalc.class).evaluate(evaluator);
        Integer firstDayOfWeek = getChildCalc(1, IntegerCalc.class).evaluate(evaluator);
        if (dateTime == null || firstDayOfWeek == null) {
            return null;
        }
        return VbaDates.weekday(dateTime, VbaDates.firstDayOfWeek(firstDayOfWeek, evaluator, "Weekday"));
    }
}
