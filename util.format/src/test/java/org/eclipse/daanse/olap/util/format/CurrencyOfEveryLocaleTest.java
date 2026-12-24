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

import java.text.DecimalFormatSymbols;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The currency format of a locale is read from its pattern, so it exists for locales whose digits are not Latin
 * and shows one symbol and a rounded amount for a currency without decimals.
 */
class CurrencyOfEveryLocaleTest {

    @ParameterizedTest
    @ValueSource(strings = { "ar-EG", "fa-IR", "th-TH-u-nu-thai" })
    void aLocaleWithOtherDigitsHasACurrencyFormat(String tag) {
        Locale locale = Locale.forLanguageTag(tag);
        String symbol = DecimalFormatSymbols.getInstance(locale).getCurrencySymbol();

        String text = Format.get("Currency", locale).format(1234.5);

        assertThat(text).contains(symbol.strip());
    }

    @ParameterizedTest
    @ValueSource(strings = { "ja-JP", "ko-KR" })
    void aCurrencyWithoutDecimalsShowsTheRoundedAmountWithOneSymbol(String tag) {
        Locale locale = Locale.forLanguageTag(tag);
        String symbol = DecimalFormatSymbols.getInstance(locale).getCurrencySymbol();

        String text = Format.get("Currency", locale).format(1234.5);

        assertThat(text).isEqualTo(symbol + "1,235");
    }

    @Test
    void aCurrencyWithDecimalsKeepsThem() {
        assertThat(Format.get("Currency", Locale.US).format(1234.5)).isEqualTo("$1,234.50");
    }
}
