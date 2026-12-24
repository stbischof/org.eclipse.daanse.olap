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

import java.util.Locale;

import org.junit.jupiter.api.Test;

/**
 * A FormatLocale registered for a locale after a format was taken from the cache gives formats with the new one.
 */
class ARegisteredLocaleReachesTheCacheTest {

    /** A locale of its own, so no other test sees the registrations. */
    static final Locale GERMAN_OF_THIS_TEST = Locale.forLanguageTag("de-DE-x-cachetest");

    static FormatLocale withThousands(FormatLocale base, char thousands) {
        return new FormatLocale(thousands, base.decimalPlaceholder(), base.dateSeparator(), base.timeSeparator(),
                base.currencySymbol(), base.currencyFormat(), base.daysOfWeekShort(), base.daysOfWeekLong(),
                base.monthsShort(), base.monthsLong(), base.amPmStrings(), GERMAN_OF_THIS_TEST);
    }

    @Test
    void theNextGetUsesTheNewlyRegisteredLocale() {
        FormatLocale german = Format.getBestFormatLocale(Locale.GERMANY);
        Format.registerFormatLocale(withThousands(german, '.'), GERMAN_OF_THIS_TEST);
        assertThat(Format.get("#,##0.00", GERMAN_OF_THIS_TEST).format(1234567.5)).isEqualTo("1.234.567,50");

        Format.registerFormatLocale(withThousands(german, ' '), GERMAN_OF_THIS_TEST);

        assertThat(Format.get("#,##0.00", GERMAN_OF_THIS_TEST).format(1234567.5)).isEqualTo("1 234 567,50");
    }
}
