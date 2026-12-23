/*
 * Copyright (c) 2024 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.vba.monthname;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Locale;

import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** MonthName in the language of the connection; out of range is an error cell, empty in is empty out. */
class MonthNameCalcTest {

    private MonthNameCalc monthNameCalc;
    private IntegerCalc monthCalc;
    private BooleanCalc abbreviateCalc;
    private Evaluator evaluator;

    @BeforeEach
    void setUp() {
        monthCalc = mock(IntegerCalc.class);
        abbreviateCalc = mock(BooleanCalc.class);
        evaluator = mock(Evaluator.class);
        when(evaluator.getConnectionLocale()).thenReturn(Locale.ENGLISH);
        monthNameCalc = new MonthNameCalc(StringType.INSTANCE, monthCalc, abbreviateCalc);
    }

    @ParameterizedTest(name = "MonthName({0}, {1}) in {2} = {3}")
    @CsvSource({ "1, false, en, January", "3, false, en, March", "3, true, en, Mar", "12, false, en, December",
            "12, true, en, Dec", "3, false, de, März", "12, false, de, Dezember", "7, false, fr, juillet" })
    void theNameInTheLanguageOfTheConnection(int month, boolean abbreviate, String language, String expected) {
        when(evaluator.getConnectionLocale()).thenReturn(Locale.forLanguageTag(language));
        when(monthCalc.evaluate(evaluator)).thenReturn(month);
        when(abbreviateCalc.evaluate(evaluator)).thenReturn(abbreviate);

        assertThat(monthNameCalc.evaluate(evaluator)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 13, -1, 100 })
    void aMonthOutsideTheRangeIsAnErrorCell(int month) {
        when(monthCalc.evaluate(evaluator)).thenReturn(month);
        when(abbreviateCalc.evaluate(evaluator)).thenReturn(false);

        assertThatThrownBy(() -> monthNameCalc.evaluate(evaluator))
                .isInstanceOf(DaanseEvaluationException.class)
                .hasMessageContaining("MonthName").hasMessageContaining(String.valueOf(month));
    }

    @Test
    void anEmptyMonthOrFlagGivesAnEmptyCell() {
        when(monthCalc.evaluate(evaluator)).thenReturn(null);
        when(abbreviateCalc.evaluate(evaluator)).thenReturn(false);
        assertThat(monthNameCalc.evaluate(evaluator)).isNull();

        when(monthCalc.evaluate(evaluator)).thenReturn(3);
        when(abbreviateCalc.evaluate(evaluator)).thenReturn(null);
        assertThat(monthNameCalc.evaluate(evaluator)).isNull();
    }

    @Test
    void withoutAConnectionLocaleTheMachinesIsUsed() {
        when(evaluator.getConnectionLocale()).thenReturn(null);
        when(monthCalc.evaluate(evaluator)).thenReturn(3);
        when(abbreviateCalc.evaluate(evaluator)).thenReturn(false);

        assertThat(monthNameCalc.evaluate(evaluator)).isEqualTo(MonthNameCalc.monthName(3, false, Locale.getDefault()));
    }

    @Test
    void shouldPreserveTypeInformation() {
        assertThat(monthNameCalc.getType()).isEqualTo(StringType.INSTANCE);
    }
}
