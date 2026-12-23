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

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;

import org.eclipse.daanse.olap.fun.DaanseEvaluationException;

/**
 * The intervals of DateAdd, DateDiff and DatePart, with VBA's meaning: DateAdd moves by the interval and
 * clamps a month's end, DateDiff counts the interval boundaries crossed (positive when the second date is
 * later), DatePart reads the field. The names are read in any case; an unknown one is an error cell
 * naming the function and the names.
 */
public enum Interval {
    yyyy, q, m, y, d, w, ww, h, n, s;

    public static Interval parse(String name, String function) {
        if (name != null) {
            for (Interval interval : values()) {
                if (interval.name().equalsIgnoreCase(name.strip())) {
                    return interval;
                }
            }
        }
        throw new DaanseEvaluationException(function + ": unknown interval '" + name
                + "'; one of yyyy, q, m, y, d, w, ww, h, n, s");
    }

    /** The date moved by a whole number of this interval. */
    public LocalDateTime add(LocalDateTime date, long amount) {
        return switch (this) {
            case yyyy -> date.plusYears(amount);
            case q -> date.plusMonths(3 * amount);
            case m -> date.plusMonths(amount);
            case y, d, w -> date.plusDays(amount);
            case ww -> date.plusWeeks(amount);
            case h -> date.plusHours(amount);
            case n -> date.plusMinutes(amount);
            case s -> date.plusSeconds(amount);
        };
    }

    /** The date moved by a number of this interval; a fraction interpolates (half a day is twelve hours). */
    public LocalDateTime add(LocalDateTime date, double amount) {
        long whole = (long) amount;
        double fraction = amount - whole;
        LocalDateTime moved = add(date, whole);
        if (fraction == 0.0) {
            return moved;
        }
        LocalDateTime next = add(date, whole + (fraction > 0 ? 1 : -1));
        Duration step = Duration.between(moved, next);
        return moved.plusNanos(Math.round(step.toNanos() * Math.abs(fraction)));
    }

    /** The boundaries of this interval crossed from the first date to the second; the week starts on the given day. */
    public long diff(LocalDateTime from, LocalDateTime to, DayOfWeek firstDayOfWeek) {
        return switch (this) {
            case yyyy -> to.getYear() - (long) from.getYear();
            case q -> (to.getYear() * 4L + to.get(IsoFields.QUARTER_OF_YEAR)) - (from.getYear() * 4L + from.get(IsoFields.QUARTER_OF_YEAR));
            case m -> (to.getYear() * 12L + to.getMonthValue()) - (from.getYear() * 12L + from.getMonthValue());
            case y, d -> to.toLocalDate().toEpochDay() - from.toLocalDate().toEpochDay();
            case w -> (to.toLocalDate().toEpochDay() - from.toLocalDate().toEpochDay()) / 7;
            case ww -> (weekStart(to.toLocalDate(), firstDayOfWeek).toEpochDay() - weekStart(from.toLocalDate(), firstDayOfWeek).toEpochDay()) / 7;
            case h -> ChronoUnit.HOURS.between(from.truncatedTo(ChronoUnit.HOURS), to.truncatedTo(ChronoUnit.HOURS));
            case n -> ChronoUnit.MINUTES.between(from.truncatedTo(ChronoUnit.MINUTES), to.truncatedTo(ChronoUnit.MINUTES));
            case s -> ChronoUnit.SECONDS.between(from.truncatedTo(ChronoUnit.SECONDS), to.truncatedTo(ChronoUnit.SECONDS));
        };
    }

    /** The part of the date this interval names. */
    public int part(LocalDateTime date, DayOfWeek firstDayOfWeek, int minimalDaysInFirstWeek) {
        return switch (this) {
            case yyyy -> date.getYear();
            case q -> date.get(IsoFields.QUARTER_OF_YEAR);
            case m -> date.getMonthValue();
            case y -> date.getDayOfYear();
            case d -> date.getDayOfMonth();
            case w -> (date.getDayOfWeek().getValue() - firstDayOfWeek.getValue() + 7) % 7 + 1;
            case ww -> weekOfYear(date.toLocalDate(), firstDayOfWeek, minimalDaysInFirstWeek);
            case h -> date.getHour();
            case n -> date.getMinute();
            case s -> date.getSecond();
        };
    }

    private static LocalDate weekStart(LocalDate date, DayOfWeek firstDayOfWeek) {
        return date.with(TemporalAdjusters.previousOrSame(firstDayOfWeek));
    }

    /**
     * VBA's calendar week: with vbFirstJan1 the week of January 1st is week 1 and the year's last days are
     * week 53; with four days or a full week required, the days before the first week belong to the last
     * week of the year before, as in a week-based year.
     */
    private static int weekOfYear(LocalDate date, DayOfWeek firstDayOfWeek, int minimalDays) {
        WeekFields fields = WeekFields.of(firstDayOfWeek, minimalDays);
        return minimalDays == 1 ? date.get(fields.weekOfYear()) : date.get(fields.weekOfWeekBasedYear());
    }
}
