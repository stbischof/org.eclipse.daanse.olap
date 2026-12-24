/*
 * Copyright (c) 2025 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.function.def.vba.formatnumber;

import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.Objects;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;

public class FormatNumberCalc extends AbstractNestedStringCalc {
    protected FormatNumberCalc(Type type, Calc<?> expressionCalc, IntegerCalc numDigitsAfterDecimalCalc,
            IntegerCalc includeLeadingDigitCalc, IntegerCalc useParensForNegativeNumbersCalc,
            IntegerCalc groupDigitsCalc) {
        super(type, expressionCalc, numDigitsAfterDecimalCalc, includeLeadingDigitCalc, useParensForNegativeNumbersCalc, groupDigitsCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        // each option from its own argument (all four were read from argument 1 in FormatNumber and
        // FormatPercent) and the locale of the connection
        Object expression = getChildCalc(0, Calc.class).evaluate(evaluator);
        Integer numDigitsAfterDecimal = getChildCalc(1, IntegerCalc.class).evaluate(evaluator);
        Integer includeLeadingDigit = getChildCalc(2, IntegerCalc.class).evaluate(evaluator);
        Integer useParensForNegativeNumbers = getChildCalc(3, IntegerCalc.class).evaluate(evaluator);
        Integer groupDigits = getChildCalc(4, IntegerCalc.class).evaluate(evaluator);
        return formatNumber(expression, numDigitsAfterDecimal, includeLeadingDigit, useParensForNegativeNumbers,
                groupDigits, Objects.requireNonNullElse(evaluator.getConnectionLocale(), Locale.getDefault()));
    }

    public static String formatNumber(Object expression, int numDigitsAfterDecimal, int includeLeadingDigit,
            int useParensForNegativeNumbers, int groupDigits) {
        return formatNumber(expression, numDigitsAfterDecimal, includeLeadingDigit, useParensForNegativeNumbers,
                groupDigits, Locale.getDefault());
    }

    /**
     * As VBA: the tristates are vbUseDefault (-2), vbTrue (-1) and vbFalse (0); the form follows the locale
     * of the connection.
     */
    public static String formatNumber(Object expression, int numDigitsAfterDecimal, int includeLeadingDigit,
            int useParensForNegativeNumbers, int groupDigits, Locale locale) {
        DecimalFormat format = (DecimalFormat) NumberFormat.getNumberInstance(locale);
        return VbaNumberOptions.apply(format, "", "", numDigitsAfterDecimal, includeLeadingDigit,
                useParensForNegativeNumbers, groupDigits).format(expression);
    }
}
