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
 *   SmartCity Jena - initial
 */
package org.eclipse.daanse.olap.util.format;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Date tokens in small letters and the text placeholders work as in VB (VB/SSAS is the measure for Format and
 * FORMAT_STRING). Friday, 15 March 2024, 13:05:09.
 */
class VbTokensAndTextPlaceholdersTest {

    private static final LocalDateTime FRIDAY = LocalDateTime.of(2024, 3, 15, 13, 5, 9);

    private static String formatted(String format, Object value) {
        return new Format(format, Locale.US).format(value);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "ddd ; Fri",
            "Ddd ; Fri",
            "dddd ; Friday",
            "yyyy-mm-dd ; 2024-03-15" })
    void dateTokensWorkInSmallLetters(String format, String expected) {
        assertThat(formatted(format, FRIDAY)).isEqualTo(expected);
    }

    @Test
    void cIsTheSameAsC() {
        assertThat(formatted("c", FRIDAY)).isEqualTo(formatted("C", FRIDAY)).doesNotContain("c");
    }

    @ParameterizedTest(name = "{0} of {1}")
    @CsvSource(delimiter = ';', quoteCharacter = '"', value = {
            "\"@@@@@\" ; abc ; \"  abc\"",
            "\"&&&&&\" ; abc ; abc",
            "\"!@@@@@\" ; abc ; \"abc  \"",
            "\"<\" ; ABC ; abc",
            "\">\" ; abc ; ABC",
            "\"(@@@)\" ; ab ; \"( ab)\"" })
    void textPlaceholdersWorkAsInVb(String format, String value, String expected) {
        assertThat(formatted(format, value)).isEqualTo(expected);
    }
}
