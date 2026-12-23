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
package org.eclipse.daanse.olap.function.def.vba.val;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Evaluators;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Val skips the blanks of a text and reads its leading number, stopping at the first foreign character. */
class ValReadsTheLeadingNumberTest {

    @Nested
    class WhenTheTextStartsWithADecimalNumber {

        @ParameterizedTest(name = "Val('{0}') is {1}")
        @CsvSource({ "123, 123.0", "123.45, 123.45", "-123, -123.0", "'.5', 0.5", "123abc, 123.0",
                "'99.99$', 99.99" })
        void theNumberBeforeTheFirstForeignCharacterComesBack(String text, double expected) {
            assertThat(val(text)).isEqualTo(expected);
        }

        @ParameterizedTest(name = "Val('{0}') is {1}")
        @CsvSource({ "'   123', 123.0", "'1 6 1 5 1 9 8', 1615198.0", "' 1615 198th Street N.E.', 1615198.0" })
        void everyBlankIsSkipped(String text, double expected) {
            assertThat(val(text)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheNumberCarriesAnExponent {

        @ParameterizedTest(name = "Val('{0}') is {1}")
        @CsvSource({ "1.5e3, 1500.0", "2E2, 200.0", "5e-1, 0.5" })
        void theExponentCounts(String text, double expected) {
            assertThat(val(text)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheTextCarriesARadixPrefix {

        @ParameterizedTest(name = "Val('{0}') is {1}")
        @CsvSource({ "'&H10', 16.0", "'&O10', 8.0", "'&O777', 511.0" })
        void thePrefixPicksTheBase(String text, double expected) {
            assertThat(val(text)).isEqualTo(expected);
        }

        @Test
        void theDigitsAreReadWithTheirSign() {
            assertThat(val("&HFFFF")).isEqualTo(-1.0);
        }

        @ParameterizedTest(name = "Val('{0}') is {1}")
        @CsvSource({ "'&hff', 255.0", "'&o10', 8.0" })
        void eitherSpellingOfThePrefixCounts(String text, double expected) {
            assertThat(val(text)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheTextHasNoLeadingNumber {

        @ParameterizedTest(name = "Val('{0}') is 0")
        @ValueSource(strings = { "hello", "", "   ", "abc123" })
        void theAnswerIsZero(String text) {
            assertThat(val(text)).isEqualTo(0.0);
        }
    }

    @Nested
    class WhenTheArgumentIsEmpty {

        @Test
        void theResultStaysEmpty() {
            assertThat(val(null)).isNull();
        }
    }

    private static Double val(String text) {
        StringCalc argument = text == null ? Calcs.nullString() : Calcs.of(text);
        return new ValCalc(NumericType.INSTANCE, argument).evaluate(Evaluators.token());
    }
}
