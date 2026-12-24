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

import java.util.List;
import java.util.Locale;

/**
 * The locales the format tests write their tables against, each with the separators and the month names it is
 * expected to bring, so that a test names a language instead of a character.
 *
 * <pre>{@code
 * FormatProbe.table().with("#,##0.00").in(FormatLocales.GERMAN).row(1234.5, "1.234,50").check();
 * }</pre>
 */
enum FormatLocales {

    /** Comma groups the thousands, a point separates the decimals. */
    ENGLISH(Locale.US, ',', '.', "January", "Jan", "Friday"),

    /** A point groups the thousands, a comma separates the decimals. */
    GERMAN(Locale.GERMANY, '.', ',', "Januar", "Jan.", "Freitag"),

    /** A narrow no-break space groups the thousands, a comma separates the decimals. */
    FRENCH(Locale.FRANCE, ' ', ',', "janvier", "janv.", "vendredi");

    private final Locale locale;
    private final char thousandSeparator;
    private final char decimalSeparator;
    private final String januaryLong;
    private final String januaryShort;
    private final String fridayLong;

    FormatLocales(Locale locale, char thousandSeparator, char decimalSeparator, String januaryLong,
            String januaryShort, String fridayLong) {
        this.locale = locale;
        this.thousandSeparator = thousandSeparator;
        this.decimalSeparator = decimalSeparator;
        this.januaryLong = januaryLong;
        this.januaryShort = januaryShort;
        this.fridayLong = fridayLong;
    }

    /** The two languages whose separators and month names differ in every column of the table. */
    static List<FormatLocales> twoLanguages() {
        return List.of(ENGLISH, GERMAN);
    }

    Locale locale() {
        return locale;
    }

    /** The format locale the engine builds from this Java locale. */
    FormatLocale formatLocale() {
        return Format.createLocale(locale);
    }

    char thousandSeparator() {
        return thousandSeparator;
    }

    char decimalSeparator() {
        return decimalSeparator;
    }

    String januaryLong() {
        return januaryLong;
    }

    String januaryShort() {
        return januaryShort;
    }

    String fridayLong() {
        return fridayLong;
    }
}
