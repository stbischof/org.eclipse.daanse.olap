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
package org.eclipse.daanse.olap.function.def.vba.cdate;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDateTimeCalc;
import org.eclipse.daanse.olap.calc.base.type.datetime.DateTexts;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;

public class CDateCalc extends AbstractNestedDateTimeCalc {


    protected CDateCalc(Type type, Calc<?> doubleCalc) {
        super(type, doubleCalc);
    }

    @Override
    public LocalDateTime evaluateInternal(Evaluator evaluator) {
        Object expression = getChildCalc(0, Calc.class).evaluate(evaluator);
        String str = String.valueOf(expression);
        if (expression instanceof LocalDateTime ldt) {
            return ldt;
        } else if (expression instanceof Date date) {
            return LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault());
        } else if (expression == null) {
            return null;
        } else {
            // the one reader of date texts (ISO date, date-time, time of day); a text that names no date is
            // an error cell, not a failed query
            return DateTexts.parse(str).orElseThrow(
                    () -> new DaanseEvaluationException("CDate: the text '" + str + "' is not a date; an ISO date or date-time, or a time of day such as 14:30:00 is"));
        }
    }


}
