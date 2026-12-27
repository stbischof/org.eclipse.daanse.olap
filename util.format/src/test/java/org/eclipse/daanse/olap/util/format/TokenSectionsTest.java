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
import java.util.Locale;

import org.eclipse.daanse.olap.util.format.internal.FormatType;
import org.junit.jupiter.api.Test;

/**
 * m after h is the minute, else the month; a date token turns the section into a date section, after which # is a
 * literal, because a token goes only with tokens of its own kind.
 */
class TokenSectionsTest {

    static final LocalDateTime TEN_PAST_SEVEN = LocalDateTime.of(2024, 3, 15, 10, 7);

    @Test
    void mAfterHIsTheMinuteElseTheMonth() {
        assertThat(Format.get("hh:mm", Locale.US).format(TEN_PAST_SEVEN)).isEqualTo("10:07");
        assertThat(Format.get("mm/dd", Locale.US).format(TEN_PAST_SEVEN)).isEqualTo("03/15");
    }

    @Test
    void afterADateTokenAHashIsALiteralAndInANumberSectionItIsADigit() {
        assertThat(Format.get("dd.mm #", Locale.US).format(TEN_PAST_SEVEN)).isEqualTo("15.03 #");
        assertThat(Format.get("0.00", Locale.US).format(5)).isEqualTo("5.00");
    }

    @Test
    void aTokenGoesWithItsOwnKindAndAnUntypedOneWithEvery() {
        FormatToken number = Format.getTokenList().stream().filter(t -> "0".equals(t.tokenValue())).findFirst()
                .orElseThrow();
        FormatToken date = Format.getTokenList().stream().filter(t -> "yyyy".equals(t.tokenValue())).findFirst()
                .orElseThrow();
        assertThat(number.compatibleWith(FormatType.NUMERIC)).isTrue();
        assertThat(number.compatibleWith(FormatType.DATE)).isFalse();
        assertThat(date.compatibleWith(FormatType.DATE)).isTrue();
        assertThat(date.compatibleWith(FormatType.NUMERIC)).isFalse();
        assertThat(number.compatibleWith(null)).isTrue();
        FormatToken literal = Format.getTokenList().stream().filter(t -> "-".equals(t.tokenValue())).findFirst()
                .orElseThrow();
        assertThat(literal.compatibleWith(FormatType.DATE)).isTrue();
        assertThat(literal.compatibleWith(FormatType.NUMERIC)).isTrue();
    }
}
