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
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDoubleCalc;

/** The days from the second date to the first; empty when either date is. */
public class DaysBetweenCalc extends AbstractNestedDoubleCalc {

    protected DaysBetweenCalc(Type type, DateTimeCalc later, DateTimeCalc earlier) {
        super(type, later, earlier);
    }

    @Override
    public Double evaluateInternal(Evaluator evaluator) {
        LocalDateTime later = getChildCalc(0, DateTimeCalc.class).evaluate(evaluator);
        LocalDateTime earlier = getChildCalc(1, DateTimeCalc.class).evaluate(evaluator);
        if (later == null || earlier == null) {
            return null;
        }
        return DateArithmetic.daysBetween(earlier, later);
    }
}
