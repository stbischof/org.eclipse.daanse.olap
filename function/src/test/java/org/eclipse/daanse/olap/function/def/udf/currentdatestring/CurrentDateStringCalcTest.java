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
package org.eclipse.daanse.olap.function.def.udf.currentdatestring;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.Locale;

import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeEvaluator;
import org.junit.jupiter.api.Test;

/**
 * CurrentDateString(format) writes the fixed start time of the query with the VB format, in the locale of
 * the connection; every evaluation formats afresh; a NULL format gives NULL, not an exception.
 */
class CurrentDateStringCalcTest {

    private static final LocalDateTime LEAP_DAY = LocalDateTime.of(2024, 2, 29, 13, 5);

    private static FakeEvaluator evaluator(Locale locale, LocalDateTime start) {
        return Fake.evaluator().build().queryStartTime(start).connectionLocale(locale);
    }

    private static CurrentDateStringCalc calc(String format) {
        return new CurrentDateStringCalc(StringType.INSTANCE, format == null ? Calcs.nullString() : Calcs.of(format));
    }

    /** The fixed start time of the query, in the format given. */
    @Test
    void theStartTimeOfTheQueryInTheFormatGiven() {
        assertThat(calc("yyyy-mm-dd").evaluate(evaluator(Locale.ENGLISH, LEAP_DAY))).isEqualTo("2024-02-29");
        assertThat(calc("hh:nn").evaluate(evaluator(Locale.ENGLISH, LEAP_DAY))).isEqualTo("13:05");
    }

    /** The month's name follows the locale of the connection, not the machine's. */
    @Test
    void theMonthsNameFollowsTheConnectionsLocale() {
        assertThat(calc("mmmm").evaluate(evaluator(Locale.GERMAN, LEAP_DAY))).isEqualTo("Februar");
        assertThat(calc("mmmm").evaluate(evaluator(Locale.ENGLISH, LEAP_DAY))).isEqualTo("February");
    }

    /** Every evaluation formats afresh. */
    @Test
    void everyEvaluationFormatsAfresh() {
        CurrentDateStringCalc calc = calc("yyyy-mm-dd");

        assertThat(calc.evaluate(evaluator(Locale.ENGLISH, LEAP_DAY))).isEqualTo("2024-02-29");
        assertThat(calc.evaluate(evaluator(Locale.ENGLISH, LEAP_DAY.plusDays(1)))).isEqualTo("2024-03-01");
    }

    /** A NULL format gives NULL. */
    @Test
    void aNullFormatGivesNull() {
        assertThat(calc(null).evaluate(evaluator(Locale.ENGLISH, LEAP_DAY))).isNull();
    }
}
