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
package org.eclipse.daanse.olap.function.def.vba;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.WeekFields;
import java.util.Locale;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;

/**
 * What the VBA date functions share: the week settings (first day of the week 1..7 as in VB, 0 for the
 * connection locale's; first week of the year 0..3), the connection locale, and the error cell for an
 * argument outside its range (a domain error is an error cell, not a failed query).
 */
public final class VbaDates {

    /** {@code DateTexts.EPOCH}, for the VBA functions. */
    public static final LocalDate EPOCH = LocalDate.of(1970, 1, 1);

    private VbaDates() {
    }

    public static Locale locale(Evaluator evaluator) {
        Locale locale = evaluator.getConnectionLocale();
        return locale == null ? Locale.getDefault() : locale;
    }

    /** VB numbering: 1 = Sunday ... 7 = Saturday; 0 takes the connection locale's first day. */
    public static DayOfWeek firstDayOfWeek(int vb, Evaluator evaluator, String function) {
        if (vb == 0) {
            return WeekFields.of(locale(evaluator)).getFirstDayOfWeek();
        }
        if (vb < 1 || vb > 7) {
            throw new DaanseEvaluationException(function + ": the first day of the week must be 0 (the locale's) or 1 (Sunday) .. 7 (Saturday), not " + vb);
        }
        return vbToDay(vb);
    }

    /** VB numbering 1..7 as a day; Sunday is 1. */
    public static DayOfWeek vbToDay(int vb) {
        return DayOfWeek.of(vb == 1 ? 7 : vb - 1);
    }

    /** A day in VB numbering; Sunday is 1. */
    public static int dayToVb(DayOfWeek day) {
        return day.getValue() % 7 + 1;
    }

    /** The minimal days of the first week: 0 the locale's, 1 vbFirstJan1, 2 vbFirstFourDays, 3 vbFirstFullWeek. */
    public static int minimalDaysInFirstWeek(int vb, Evaluator evaluator, String function) {
        return switch (vb) {
            case 0 -> WeekFields.of(locale(evaluator)).getMinimalDaysInFirstWeek();
            case 1 -> 1;
            case 2 -> 4;
            case 3 -> 7;
            default -> throw new DaanseEvaluationException(function + ": the first week of the year must be 0 (the locale's), 1 (the week of January 1st), 2 (the first week with four days) or 3 (the first full week), not " + vb);
        };
    }

    /** The weekday of a date counted from the first day of the week: 1..7. */
    public static int weekday(LocalDateTime date, DayOfWeek first) {
        return (date.getDayOfWeek().getValue() - first.getValue() + 7) % 7 + 1;
    }
}
