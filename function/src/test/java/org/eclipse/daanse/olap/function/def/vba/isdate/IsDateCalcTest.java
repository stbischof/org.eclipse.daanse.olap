/*
 * Copyright (c) 2025 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.function.def.vba.isdate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.BooleanType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class IsDateCalcTest {

    private IsDateCalc isDateCalc;
    private Calc<Object> inputCalc;
    private Evaluator evaluator;

    @BeforeEach
    void setUp() {
        inputCalc = mock(Calc.class);
        evaluator = mock(Evaluator.class);
        isDateCalc = new IsDateCalc(BooleanType.INSTANCE, inputCalc);
    }

    @ParameterizedTest(name = "{0}: isDate({1}) = {2}")
    @MethodSource("arguments")
    @DisplayName("Should validate date expressions correctly")
    void shouldValidateDateExpressions(String testName, Object input, Boolean expected) {
        when(inputCalc.evaluate(evaluator)).thenReturn(input);

        Boolean result = isDateCalc.evaluate(evaluator);

        assertThat(result).isEqualTo(expected);
    }

    static Stream<Arguments> arguments() {
        // IsDate answers whether CDate reads the value: ISO dates and clock times; against Analysis Services
        // only the locale forms differ, a deliberate deviation
        return Stream.of(
                // dates
                Arguments.of("date object", new Date(), true), Arguments.of("valid time format", "4:35:47 PM", true),
                Arguments.of("iso date", "2024-03-01", true), Arguments.of("leap day", "2024-02-29", true),
                Arguments.of("iso date and time", "2024-03-01 10:30", true),
                Arguments.of("simple time", "12:30", true), Arguments.of("24-hour time", "13:45:00", true),
                Arguments.of("AM time", "9:15 AM", true), Arguments.of("PM time", "3:30 PM", true),

                // no dates
                Arguments.of("null value", null, false), Arguments.of("empty string", "", false),
                Arguments.of("random text", "not a date", false), Arguments.of("invalid time", "25:30:00", false),
                Arguments.of("end of day", "24:00:00", false), Arguments.of("invalid minutes", "13:75:00", false),
                Arguments.of("no such day", "2024-02-30", false), Arguments.of("number as string", "123", false),
                Arguments.of("boolean value", true, false), Arguments.of("integer", 42, false),
                Arguments.of("double", 3.14, false), Arguments.of("partial date", "October", false),
                // a locale form CDate does not read; Analysis Services reads it
                Arguments.of("english long date", "October 19, 1962", false));
    }

    @Test
    @DisplayName("Should preserve type information")
    void shouldPreserveTypeInformation() {
        assertThat(isDateCalc.getType()).isEqualTo(BooleanType.INSTANCE);
    }
}