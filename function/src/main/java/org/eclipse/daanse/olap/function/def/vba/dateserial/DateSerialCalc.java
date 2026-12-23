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
package org.eclipse.daanse.olap.function.def.vba.dateserial;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDateTimeCalc;

public class DateSerialCalc extends AbstractNestedDateTimeCalc {

    protected DateSerialCalc(Type type, IntegerCalc yearCalc, IntegerCalc monthCalc, IntegerCalc dayCalc) {
        super(type,yearCalc, monthCalc, dayCalc);
    }

    @Override
    public LocalDateTime evaluateInternal(Evaluator evaluator) {
        Integer year = getChildCalc(0, IntegerCalc.class).evaluate(evaluator);
        Integer month = getChildCalc(1, IntegerCalc.class).evaluate(evaluator);
        Integer day = getChildCalc(2, IntegerCalc.class).evaluate(evaluator);
        if (year == null || month == null || day == null) {
            return null;
        }
        // VBA: a two-digit year is 2000..2029 or 1930..1999; month and day carry over in both directions
        // (month 13 is January of the next year, day 0 the last day of the month before)
        int fullYear = year >= 0 && year <= 29 ? 2000 + year : year >= 30 && year <= 99 ? 1900 + year : year;
        return LocalDate.of(fullYear, 1, 1).plusMonths(month - 1L).plusDays(day - 1L).atStartOfDay();
    }

}
