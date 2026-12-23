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
package org.eclipse.daanse.olap.function.def.vba.cdbl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.exceptions.InvalidArgumentException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CDblCalcTest {

    private CDblCalc cDblCalc;
    private Calc<Object> calc;
    private Evaluator evaluator;

    @BeforeEach
    void setUp() {
        calc = mock(Calc.class);
        evaluator = mock(Evaluator.class);
        // a text is read in the signs of the connection: English, as the servers the expectations come from
        when(evaluator.getConnectionLocale()).thenReturn(Locale.US);
        cDblCalc = new CDblCalc(NumericType.INSTANCE, calc);
    }

    @ParameterizedTest(name = "{0}: CDbl({1}) = {2}")
    @MethodSource("validArguments")
    @DisplayName("Should convert values to double correctly")
    void shouldConvertToDouble(String testName, Object input, Double expected) {
        when(calc.evaluate(evaluator)).thenReturn(input);

        Double result = cDblCalc.evaluate(evaluator);

        assertThat(result).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}: CDbl(\"{1}\")")
    @MethodSource("invalidArguments")
    @DisplayName("Should refuse invalid strings in the name of CDbl")
    void shouldRefuseInvalidStrings(String testName, String invalidString) {
        when(calc.evaluate(evaluator)).thenReturn(invalidString);

        assertThatThrownBy(() -> cDblCalc.evaluate(evaluator)).isInstanceOf(InvalidArgumentException.class)
                .hasMessageContaining("CDbl");
    }

    static Stream<Arguments> validArguments() {
        return Stream.of(Arguments.of("integer", 42, 42.0), Arguments.of("long", 42L, 42.0),
                Arguments.of("float", 3.14f, 3.140000104904175), Arguments.of("double", 3.14159, 3.14159),
                Arguments.of("byte", (byte) 10, 10.0), Arguments.of("short", (short) 100, 100.0),
                Arguments.of("string integer", "42", 42.0), Arguments.of("string double", "3.14159", 3.14159),
                Arguments.of("string negative", "-42.5", -42.5), Arguments.of("string zero", "0", 0.0),
                Arguments.of("string scientific", "1.23E+5", 123000.0),
                // VBA's rule in the connection's signs, as Analysis Services reads them
                //
                Arguments.of("string grouped", "1,234.5", 1234.5), Arguments.of("string with blanks", " 12 ", 12.0),
                Arguments.of("string hexadecimal", "&H10", 16.0));
    }

    static Stream<Arguments> invalidArguments() {
        return Stream.of(Arguments.of("empty string", ""), Arguments.of("non-numeric string", "hello"),
                Arguments.of("mixed alphanumeric", "123abc"), Arguments.of("special characters", "!@#$%"),
                // Java's names of the special doubles: Analysis Services answers Type mismatch
                Arguments.of("string infinity", "Infinity"), Arguments.of("string negative infinity", "-Infinity"),
                Arguments.of("string NaN", "NaN"));
    }
}