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
import java.time.temporal.ChronoUnit;

/**
 * Dates and numbers of days, as Analysis Services reckons them: a
 * date plus a number is the date that many days later, a fraction being part of a day (CDate("2024-03-05") + 0.5
 * is noon), and a date minus a date is the number of days between them, 4 for 5 March less 1 March.
 */
final class DateArithmetic {

    private static final double MILLIS_A_DAY = 86_400_000d;

    private DateArithmetic() {
    }

    static LocalDateTime plusDays(LocalDateTime date, double days) {
        return date.plus(Math.round(days * MILLIS_A_DAY), ChronoUnit.MILLIS);
    }

    static double daysBetween(LocalDateTime from, LocalDateTime to) {
        return ChronoUnit.MILLIS.between(from, to) / MILLIS_A_DAY;
    }
}
