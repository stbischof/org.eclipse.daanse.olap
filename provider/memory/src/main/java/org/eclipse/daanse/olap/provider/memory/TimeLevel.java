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
package org.eclipse.daanse.olap.provider.memory;

import java.time.LocalDate;
import java.time.Month;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/** The parts of a date that make the levels of a time hierarchy, and the key each gives a member. */
public enum TimeLevel {

    /** 2024 */
    YEAR,
    /** Q1 */
    QUARTER,
    /** Jan */
    MONTH,
    /** 17 */
    DAY;

    public Object key(LocalDate date) {
        return switch (this) {
        case YEAR -> date.getYear();
        case QUARTER -> "Q" + ((date.getMonthValue() - 1) / 3 + 1);
        case MONTH -> date.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
        case DAY -> date.getDayOfMonth();
        };
    }

    /** The number of the month a MONTH key names, 1 to 12; 13 for any other key, which then sorts after the months. */
    static int monthNumber(Object key) {
        for (Month month : Month.values()) {
            if (month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).equals(key)) {
                return month.getValue();
            }
        }
        return 13;
    }

    /** The key path of a date under the levels, as a fact names it: {@code fact.at("Time", keyPath(day, ...))}. */
    public static Object[] keyPath(LocalDate date, TimeLevel... levels) {
        // a day is a day of a month: without the month above it, the same day number would stand for twelve days
        List<TimeLevel> named = List.of(levels);
        if (named.contains(DAY) && !named.contains(MONTH)) {
            throw new IllegalArgumentException("A key path with DAY needs MONTH above it, was " + named);
        }
        Object[] path = new Object[levels.length];
        for (int i = 0; i < levels.length; i++) {
            path[i] = levels[i].key(date);
        }
        return path;
    }
}
