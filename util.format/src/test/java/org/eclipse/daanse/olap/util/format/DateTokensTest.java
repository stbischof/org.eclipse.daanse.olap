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

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;

/**
 * The date tokens of VB: the general date C, week, quarter, day of the year and year, and the AM/PM tokens.
 */
class DateTokensTest {

    @Test
    void cShowsTheTimeOnlyWhenItIsNotMidnightAndWithoutFractionsOfASecond() {
        Format c = Format.get("C", Locale.US);

        String midnight = c.format(LocalDateTime.of(2024, 3, 15, 0, 0));
        String afternoon = c.format(LocalDateTime.of(2024, 3, 15, 14, 30, 5));
        String withMillis = c.format(LocalDateTime.of(2024, 3, 15, 14, 30, 5, 750_000_000));

        // the short date of the locale (3/15/24 in English), then the time only where there is one
        assertThat(midnight).isEqualTo("3/15/24");
        assertThat(afternoon).startsWith(midnight + " ").contains("30:05");
        assertThat(withMillis).isEqualTo(afternoon);
    }

    @Test
    void weekQuarterDayOfTheYearAndYearAcrossTheTurnOfTheYear() {
        LocalDateTime lastOf2023 = LocalDateTime.of(2023, 12, 31, 0, 0);
        LocalDateTime firstOf2024 = LocalDateTime.of(2024, 1, 1, 0, 0);
        LocalDateTime lateIn2024 = LocalDateTime.of(2024, 12, 30, 0, 0);
        LocalDateTime year999 = LocalDateTime.of(999, 6, 1, 0, 0);
        FormatProbe.table().in(FormatLocales.ENGLISH)
                .with("w").row(lastOf2023, "1").row(firstOf2024, "2")
                .with("ww").row(lastOf2023, "53").row(firstOf2024, "1").row(lateIn2024, "53")
                .with("q").row(lastOf2023, "4").row(firstOf2024, "1")
                .with("y").row(lastOf2023, "365").row(lateIn2024, "365")
                .with("yy").row(firstOf2024, "24").row(year999, "99")
                .with("yyyy").row(firstOf2024, "2024").row(year999, "0999")
                .check();
    }

    @Test
    void theFixedAmPmTokensKeepTheirSpellingAndAmpmComesFromTheLocale() {
        LocalDateTime threePm = LocalDateTime.of(2024, 3, 15, 15, 0);
        FormatLocale german = new FormatLocale('.', ',', ".", ":", "EUR", null, null, null, null, null,
                List.of("vorm.", "nachm."), Locale.GERMANY);
        FormatProbe.table().in("german with own am/pm", german)
                .with("AM/PM").row(threePm, "PM")
                .with("am/pm").row(threePm, "pm")
                .with("A/P").row(threePm, "P")
                .with("a/p").row(threePm, "p")
                .with("AMPM").row(threePm, "nachm.")
                .check();
    }

    @Test
    void aDateUnderANumberFormatIsTheSerialDayOfVbWithTheFractionOfTheDay() {
        FormatProbe.table().in(FormatLocales.ENGLISH).with("0.00")
                .row(LocalDateTime.of(1899, 12, 31, 0, 0), "1.00")
                .row(LocalDateTime.of(1900, 1, 1, 0, 0), "2.00")
                .row(LocalDateTime.of(1900, 3, 1, 0, 0), "61.00")
                .row(LocalDateTime.of(2024, 1, 1, 0, 0), "45292.00")
                .row(LocalDateTime.of(2024, 3, 15, 12, 0), "45366.50")
                .check();
    }
}
