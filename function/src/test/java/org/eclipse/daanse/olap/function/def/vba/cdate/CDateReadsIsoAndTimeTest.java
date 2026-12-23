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
package org.eclipse.daanse.olap.function.def.vba.cdate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Evaluators;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** CDate keeps a date as it is, reads the ISO forms and a bare clock time, and refuses every other text. */
class CDateReadsIsoAndTimeTest {

    private static final LocalDate EPOCH = LocalDate.of(1970, 1, 1);

    @Nested
    class WhenTheArgumentIsAlreadyADate {

        @Test
        void itComesBackUnchanged() {
            LocalDateTime moment = LocalDateTime.of(2024, 3, 5, 14, 30);
            assertThat(cDate(moment)).isEqualTo(moment);
        }

        @Test
        void aMomentOfTheOlderDateTypeKeepsItsWallClockReading() {
            LocalDateTime moment = LocalDateTime.of(2024, 3, 5, 14, 30);
            Date older = Date.from(moment.atZone(ZoneId.systemDefault()).toInstant());
            assertThat(cDate(older)).isEqualTo(moment);
        }
    }

    @Nested
    class WhenTheTextIsAnIsoDate {

        @Test
        void theDayStartsAtMidnight() {
            assertThat(cDate("2024-03-05")).isEqualTo(LocalDateTime.of(2024, 3, 5, 0, 0));
        }

        @Test
        void anIsoDateWithATimeKeepsThatTime() {
            assertThat(cDate("2024-03-05T14:30:15")).isEqualTo(LocalDateTime.of(2024, 3, 5, 14, 30, 15));
        }
    }

    @Nested
    class WhenTheTextIsOnlyAClockTime {

        @ParameterizedTest(name = "CDate('{0}') is {1}:{2}:{3} on the first of January 1970")
        @CsvSource({ "14:30:15, 14, 30, 15", "2:30:00 PM, 14, 30, 0", "12:00:00 AM, 0, 0, 0",
                "12:00:00 PM, 12, 0, 0", "1:05:09 AM, 1, 5, 9" })
        void thatTimeSitsOnTheFirstOfJanuaryNineteenSeventy(String text, int hour, int minute, int second) {
            assertThat(cDate(text)).isEqualTo(EPOCH.atTime(hour, minute, second));
        }
    }

    @Nested
    class WhenTheArgumentIsEmpty {

        @Test
        void theResultStaysEmpty() {
            assertThat(cDate(null)).isNull();
        }
    }

    @Nested
    class WhenTheTextIsNeitherIsoNorAClockTime {

        @ParameterizedTest(name = "CDate('{0}') is refused")
        @ValueSource(strings = { "March 5, 1962", "45000", "45000.0", "", "24:00:00", "25:30:00" })
        void theConversionIsRefusedWithTheTextInTheMessage(String text) {
            assertThatThrownBy(() -> cDate(text)).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("CDate").hasMessageContaining(text);
        }
    }

    /** The ISO form with a blank instead of the T, as a database writes it, is read too. */
    @Test
    void aBlankInsteadOfTheTIsRead() {
        Assertions.assertThat(cDate("2024-03-05 14:30:15")).isEqualTo(LocalDateTime.of(2024, 3, 5, 14, 30, 15));
    }

    private static LocalDateTime cDate(Object value) {
        Calc<?> argument = Calcs.answering(DoubleCalc.class, evaluator -> value);
        return new CDateCalc(DateTimeType.INSTANCE, argument).evaluate(Evaluators.token());
    }
}
