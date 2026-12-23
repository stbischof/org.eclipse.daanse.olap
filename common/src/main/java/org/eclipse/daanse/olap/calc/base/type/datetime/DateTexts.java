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
package org.eclipse.daanse.olap.calc.base.type.datetime;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The texts that count as a date: an ISO date or date-time (also with a blank instead of the T), or a
 * time of day, which sits on 1970-01-01, the fixed origin of every time-only value here (VBA's origin is
 * 1899-12-30). CDate, DateValue, TimeValue and every function with a date parameter read a text through
 * this one place.
 */
public final class DateTexts {

    /** The day every time-only value sits on. */
    public static final LocalDate EPOCH = LocalDate.of(1970, 1, 1);

    /**
     * Clock times, resolved strictly: 24:00:00 names no time, as Analysis Services answers IsDate; the smart
     * resolver read it as midnight.
     */
    private static final List<DateTimeFormatter> TIMES = Stream.of(
            DateTimeFormatter.ofPattern("HH:mm:ss.SSS"),
            DateTimeFormatter.ofPattern("HH:mm:ss"),
            DateTimeFormatter.ofPattern("H:mm:ss"),
            DateTimeFormatter.ofPattern("HH:mm"),
            DateTimeFormatter.ofPattern("H:mm"),
            DateTimeFormatter.ofPattern("h:mm:ss a", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("hh:mm:ss a", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
            .map(format -> format.withResolverStyle(ResolverStyle.STRICT)).toList();

    private DateTexts() {
    }

    /** The date the text names, or empty when it names none. */
    public static Optional<LocalDateTime> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String t = text.strip();
        if (t.length() > 10 && t.charAt(10) == ' ' && t.charAt(4) == '-') {
            t = t.substring(0, 10) + 'T' + t.substring(11);
        }
        try {
            return Optional.of(LocalDateTime.parse(t));
        } catch (DateTimeParseException ignored) {
            // not a date-time
        }
        try {
            return Optional.of(LocalDate.parse(t).atStartOfDay());
        } catch (DateTimeParseException ignored) {
            // not a date
        }
        for (DateTimeFormatter time : TIMES) {
            try {
                return Optional.of(LocalTime.parse(t, time).atDate(EPOCH));
            } catch (DateTimeParseException ignored) {
                // the next pattern
            }
        }
        return Optional.empty();
    }
}
