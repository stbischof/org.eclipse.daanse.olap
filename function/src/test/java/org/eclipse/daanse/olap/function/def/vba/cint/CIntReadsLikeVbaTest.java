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
package org.eclipse.daanse.olap.function.def.vba.cint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Evaluators;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/** CInt makes a whole number of its argument, rounding a half to the even neighbour as VBA does. */
class CIntReadsLikeVbaTest {

    @Nested
    class WhenTheArgumentIsADouble {

        @ParameterizedTest(name = "CInt({0}) is {1}")
        @CsvSource({ "0.0, 0", "42.0, 42", "-42.0, -42", "42.3, 42", "42.7, 43", "-42.7, -43" })
        void theNearestWholeNumberComesBack(double value, int expected) {
            assertThat(cInt(value)).isEqualTo(expected);
        }

        @ParameterizedTest(name = "CInt({0}) is {1}")
        @CsvSource({ "2.5, 2", "3.5, 4", "-2.5, -2", "-3.5, -4" })
        void aHalfGoesToTheEvenNeighbour(double value, int expected) {
            assertThat(cInt(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheArgumentIsADecimalOfArbitraryScale {

        @ParameterizedTest(name = "CInt({0}) is {1}")
        @MethodSource
        void aHalfGoesToTheEvenNeighbour(BigDecimal value, int expected) {
            assertThat(cInt(value)).isEqualTo(expected);
        }

        static Stream<Arguments> aHalfGoesToTheEvenNeighbour() {
            return Stream.of(Arguments.of(new BigDecimal("2.5"), 2), Arguments.of(new BigDecimal("3.5"), 4),
                    Arguments.of(new BigDecimal("42.7"), 43), Arguments.of(new BigDecimal("42"), 42));
        }
    }

    @Nested
    class WhenTheArgumentIsAText {

        @ParameterizedTest(name = "CInt('{0}') is {1}")
        @CsvSource({ "42, 42", "-42, -42", "0, 0" })
        void aWholeNumberIsReadFromIt(String value, int expected) {
            assertThat(cInt(value)).isEqualTo(expected);
        }

        @ParameterizedTest(name = "CInt('{0}') is {1}")
        @CsvSource({ "42.7, 43", "2.5, 2", "3.5, 4", "-42.7, -43" })
        void aFractionInItIsRoundedTheSameWay(String value, int expected) {
            assertThat(cInt(value)).isEqualTo(expected);
        }

        /**
         * The text is read in the signs of the connection's locale, as Analysis Services reads CLng("1,234") as 1234
         * Java's own reading refused the grouping.
         */
        @ParameterizedTest(name = "CInt('{0}') is {1}")
        @CsvSource({ "'1,234', 1234", "'  12 ', 12" })
        void groupingAndBlanksAreReadAsVbaReadsThem(String value, int expected) {
            assertThat(cInt(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheArgumentIsEmpty {

        @Test
        void theResultStaysEmpty() {
            assertThat(cInt(null)).isNull();
        }
    }

    @Nested
    class WhenTheNumberIsOutsideTheRangeOfAWholeNumber {

        @Test
        void theConversionIsRefused() {
            assertThatThrownBy(() -> cInt(1.0e19)).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("CInt").hasMessageContaining("1.0E19");
        }
    }

    @Nested
    class WhenTheTextSpellsNoNumber {

        @Test
        void theConversionIsRefused() {
            assertThatThrownBy(() -> cInt("seven")).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("CInt").hasMessageContaining("seven");
        }
    }

    private static Integer cInt(Object value) {
        Calc<?> argument = Calcs.answering(DoubleCalc.class, evaluator -> value);
        return new CIntCalc(NumericType.INSTANCE, argument).evaluate(Evaluators.inLocale(Locale.US));
    }
}
