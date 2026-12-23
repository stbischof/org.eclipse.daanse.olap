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
package org.eclipse.daanse.olap.function.def.vba.dateadd;

import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.calc.DateTimeCalc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDateTimeCalc;

/** DateAdd(interval, number, date): the date moved; an empty operand gives an empty cell. */
public class DateAddCalc extends AbstractNestedDateTimeCalc {

    protected DateAddCalc(Type type, StringCalc stringCalc, DoubleCalc doubleCalc, DateTimeCalc dateTimeCalc) {
        super(type, stringCalc, doubleCalc, dateTimeCalc);
    }

    @Override
    public LocalDateTime evaluateInternal(Evaluator evaluator) {
        String intervalName = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        Double number = getChildCalc(1, DoubleCalc.class).evaluate(evaluator);
        LocalDateTime dateTime = getChildCalc(2, DateTimeCalc.class).evaluate(evaluator);
        if (intervalName == null || number == null || dateTime == null) {
            return null;
        }
        return Interval.parse(intervalName, "DateAdd").add(dateTime, number);
    }
}
