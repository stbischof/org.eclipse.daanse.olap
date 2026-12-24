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
package org.eclipse.daanse.olap.function.def.vba.formatdatetime;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

import org.eclipse.daanse.olap.api.calc.DateTimeCalc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.function.def.vba.VbaDates;

/**
 * FormatDateTime(date[, namedFormat]) in the locale of the connection: 0 general (VBA leaves a time of
 * midnight and a date at the origin out), 1 the long date, 2 the short date, 3 the long time, 4 HH:mm.
 * The long and short forms are the locale's own patterns, not the US regional defaults.
 */
public class FormatDateTimeCalc extends AbstractNestedStringCalc {

    private static final DateTimeFormatter SHORT_TIME = DateTimeFormatter.ofPattern("HH:mm");

    protected FormatDateTimeCalc(Type type, final DateTimeCalc dateCalc, final IntegerCalc namedFormatCalc) {
        super(type, dateCalc, namedFormatCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        LocalDateTime dateTime = getChildCalc(0, DateTimeCalc.class).evaluate(evaluator);
        Integer namedFormat = getChildCalc(1, IntegerCalc.class).evaluate(evaluator);
        if (dateTime == null || namedFormat == null) {
            return null;
        }
        return formatDateTime(dateTime, namedFormat, VbaDates.locale(evaluator));
    }

    public static String formatDateTime(LocalDateTime dateTime, int namedFormat, Locale locale) {
        return switch (namedFormat) {
            case 0 -> general(dateTime, locale);
            case 1 -> dateTime.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale));
            case 2 -> dateTime.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale));
            case 3 -> dateTime.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale));
            case 4 -> dateTime.format(SHORT_TIME);
            default -> throw new DaanseEvaluationException("FormatDateTime: the named format must be 0 (general), 1 (long date), 2 (short date), 3 (long time) or 4 (short time), not " + namedFormat);
        };
    }

    private static String general(LocalDateTime dateTime, Locale locale) {
        if (dateTime.toLocalDate().equals(VbaDates.EPOCH)) {
            return dateTime.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale));
        }
        if (dateTime.toLocalTime().equals(LocalTime.MIDNIGHT)) {
            return dateTime.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale));
        }
        return dateTime.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT, FormatStyle.MEDIUM).withLocale(locale));
    }
}
