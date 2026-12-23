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
package org.eclipse.daanse.olap.function.def.vba.isdate;


import java.time.temporal.Temporal;
import java.util.Date;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedBooleanCalc;
import org.eclipse.daanse.olap.calc.base.type.datetime.DateTexts;

public class IsDateCalc extends AbstractNestedBooleanCalc {

    protected IsDateCalc(Type type, Calc<?> doubleCalc) {
        super(type, doubleCalc);
    }

    /**
     * Whether CDate reads the value: a date value itself (Now(), a date cell), or a text naming an ISO date or
     * date-time or a clock time (DateTexts, the one place every date function reads a text through keeps CDate to
     * these forms, VBA's and Analysis Services' locale forms such as "03/01/2024" stay a deviation). The own lenient
     * parser this replaces read "25:30:00" as a time and missed "2024-03-01" (Analysis Services the other way round).
     */
    @Override
    public Boolean evaluateInternal(Evaluator evaluator) {
        Object expression = getChildCalc(0, Calc.class).evaluate(evaluator);
        if (expression instanceof Date || expression instanceof Temporal) {
            return true;
        }
        return expression instanceof CharSequence text && DateTexts.parse(text.toString()).isPresent();
    }

}
