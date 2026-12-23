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
package org.eclipse.daanse.olap.function.def.vba.cstr;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.Locale;

import org.junit.jupiter.api.Test;

/**
 * How CStr writes a number and a date, as Analysis Services does.
 */
class CStrCalcTest {

    @Test
    void aWholeNumberHasNoDecimalPoint() {
        assertThat(CStrCalc.number(2)).isEqualTo("2");
        assertThat(CStrCalc.number(1234567.5)).isEqualTo("1234567.5");
        assertThat(CStrCalc.number(-0.5)).isEqualTo("-0.5");
        assertThat(CStrCalc.number(0)).isEqualTo("0");
    }

    @Test
    void fifteenSignificantDigitsHideTheBinaryRest() {
        assertThat(CStrCalc.number(0.1 + 0.2)).isEqualTo("0.3");
        assertThat(CStrCalc.number(1d / 3)).isEqualTo("0.333333333333333");
    }

    @Test
    void fromFifteenPositionsOnTheExponentIsWritten() {
        assertThat(CStrCalc.number(1e14)).isEqualTo("100000000000000");
        assertThat(CStrCalc.number(1e15 / 3)).isEqualTo("333333333333333");
        assertThat(CStrCalc.number(1e15)).isEqualTo("1E+15");
        assertThat(CStrCalc.number(2.5e16)).isEqualTo("2.5E+16");
        assertThat(CStrCalc.number(1e300)).isEqualTo("1E+300");
    }

    @Test
    void aSmallNumberStaysPlainWhileItsDecimalsFitInFifteenPositions() {
        assertThat(CStrCalc.number(1e-15)).isEqualTo("0.000000000000001");
        assertThat(CStrCalc.number(-1.5e-6)).isEqualTo("-0.0000015");
        assertThat(CStrCalc.number(1e-16)).isEqualTo("1E-16");
        assertThat(CStrCalc.number(1.23456789e-8)).isEqualTo("1.23456789E-08");
        assertThat(CStrCalc.number(1.5e-20)).isEqualTo("1.5E-20");
    }

    @Test
    void aDateIsWrittenInTheShortFormOfTheLocaleWithAFourDigitYear() {
        assertThat(CStrCalc.date(LocalDateTime.of(2024, 3, 5, 0, 0), Locale.US)).isEqualTo("3/5/2024");
        assertThat(CStrCalc.date(LocalDateTime.of(2024, 12, 25, 0, 0), Locale.US)).isEqualTo("12/25/2024");
        assertThat(CStrCalc.date(LocalDateTime.of(2024, 3, 5, 0, 0), Locale.GERMANY)).isEqualTo(String.join(".", "05", "03", "2024"));
    }

    @Test
    void aTimeOfDayFollowsTheDateUnlessItIsMidnight() {
        assertThat(CStrCalc.date(LocalDateTime.of(2024, 3, 5, 14, 30, 15), Locale.US))
                .isEqualTo("3/5/2024 2:30:15 PM");
        assertThat(CStrCalc.date(LocalDateTime.of(2024, 3, 5, 14, 30, 15), Locale.GERMANY))
                .isEqualTo(String.join(".", "05", "03", "2024") + " 14:30:15");
    }
}
