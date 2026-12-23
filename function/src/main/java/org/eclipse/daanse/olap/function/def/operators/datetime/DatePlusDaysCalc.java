/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.operators.datetime;

import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.calc.DateTimeCalc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDateTimeCalc;

/** A date moved by a number of days, forward or, with sign -1, back; an empty number counts as nought, as in -. */
public class DatePlusDaysCalc extends AbstractNestedDateTimeCalc {

    private final int sign;

    protected DatePlusDaysCalc(Type type, DateTimeCalc date, DoubleCalc days, int sign) {
        super(type, date, days);
        this.sign = sign;
    }

    @Override
    public LocalDateTime evaluateInternal(Evaluator evaluator) {
        LocalDateTime date = getChildCalc(0, DateTimeCalc.class).evaluate(evaluator);
        if (date == null) {
            return null;
        }
        Double days = getChildCalc(1, DoubleCalc.class).evaluate(evaluator);
        return NullSemantics.isNull(days) ? date : DateArithmetic.plusDays(date, sign * days);
    }
}
