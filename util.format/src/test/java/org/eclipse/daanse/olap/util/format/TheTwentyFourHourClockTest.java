/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.util.format;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

/**
 * HH shows the hours of the day from 0 to 23 whether an AM/PM token stands before or after it; h with AM/PM shows
 * the twelve-hour clock.
 */
class TheTwentyFourHourClockTest {

    static final LocalDateTime FIVE_PAST_ONE_PM = LocalDateTime.of(2024, 3, 15, 13, 5);

    @Test
    void hhKeepsTheHourOfTheDayOnEitherSideOfAmPm() {
        FormatProbe.table().in(FormatLocales.ENGLISH)
                .with("AM/PM HH:mm").row(FIVE_PAST_ONE_PM, "PM 13:05")
                .with("HH:mm AM/PM").row(FIVE_PAST_ONE_PM, "13:05 PM")
                .with("h:mm AM/PM").row(FIVE_PAST_ONE_PM, "1:05 PM")
                .check();
    }
}
