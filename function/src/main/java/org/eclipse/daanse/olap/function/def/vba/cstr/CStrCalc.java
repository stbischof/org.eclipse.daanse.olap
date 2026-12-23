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
package org.eclipse.daanse.olap.function.def.vba.cstr;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.chrono.IsoChronology;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.FormatStyle;
import java.util.Date;
import java.util.Locale;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;
import org.eclipse.daanse.olap.function.def.vba.VbaDates;

/**
 * CStr as Analysis Services answers it: a whole-number type as it is,
 * a double in fifteen positions without a decimal point when whole (0.1 + 0.2 is "0.3", see {@link #number}), a
 * truth value as VBA's number (-1, 0), a date in the short form of the connection's locale with a four-digit year,
 * its time after it unless midnight ("3/5/2024 2:30:15 PM" in English), a text as it is, NULL as NULL.
 */
public class CStrCalc extends AbstractNestedStringCalc {

    private static final MathContext DIGITS = new MathContext(15);

    protected CStrCalc(Type type, Calc<?> calc) {
        super(type, calc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        Object value = getChildCalc(0, Calc.class).evaluate(evaluator);
        if (value == null) {
            return null;
        }
        if (value == NotLoaded.INSTANCE) {
            return "";
        }
        if (value instanceof Boolean bool) {
            return bool ? "-1" : "0";
        }
        if (value instanceof Integer || value instanceof Long || value instanceof Short || value instanceof Byte
                || value instanceof BigInteger) {
            return value.toString();
        }
        if (value instanceof Number number) {
            return number(number.doubleValue());
        }
        if (value instanceof LocalDateTime dateTime) {
            return date(dateTime, VbaDates.locale(evaluator));
        }
        if (value instanceof LocalDate date) {
            return date(date.atStartOfDay(), VbaDates.locale(evaluator));
        }
        if (value instanceof Date date) {
            return date(LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault()), VbaDates.locale(evaluator));
        }
        return String.valueOf(value);
    }

    /**
     * A double in VBA's fifteen positions, as Analysis Services writes it: rounded to fifteen significant digits,
     * plain unless it reaches 1E+15 or its plain form would need more than fifteen decimals (1E-15 is
     * 0.000000000000001, 1E-16 and 1.23456789E-08 take the exponent, which has at least two digits).
     */
    static String number(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return String.valueOf(value);
        }
        if (value == 0) {
            return "0";
        }
        BigDecimal rounded = new BigDecimal(value).round(DIGITS).stripTrailingZeros();
        int exponent = rounded.precision() - rounded.scale() - 1;
        if (exponent >= 15 || rounded.scale() > 15) {
            String mantissa = rounded.movePointLeft(exponent).stripTrailingZeros().toPlainString();
            return mantissa + "E" + (exponent < 0 ? "-" : "+") + String.format("%02d", Math.abs(exponent));
        }
        return rounded.toPlainString();
    }

    static String date(LocalDateTime dateTime, Locale locale) {
        String time = dateTime.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale))
                .replace('\u202f', ' ');
        if (dateTime.toLocalDate().equals(VbaDates.EPOCH)) {
            return time;
        }
        String pattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null,
                IsoChronology.INSTANCE, locale);
        if (!pattern.contains("yyy")) {
            pattern = pattern.replace("yy", "yyyy");
        }
        String date = dateTime.format(DateTimeFormatter.ofPattern(pattern, locale));
        return dateTime.toLocalTime().equals(LocalTime.MIDNIGHT) ? date : date + " " + time;
    }
}
