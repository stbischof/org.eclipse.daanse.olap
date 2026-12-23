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
package org.eclipse.daanse.olap.function.def.vba.integer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Evaluators;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Int goes down to the whole number below its argument, so a negative fraction lands one step lower. */
class IntGoesDownToTheLowerWholeNumberTest {

    @Nested
    class WhenTheNumberIsPositive {

        @ParameterizedTest(name = "Int({0}) is {1}")
        @CsvSource({ "0.0, 0", "0.5, 0", "5.9, 5", "42.0, 42", "42.7, 42" })
        void theFractionFallsAway(double value, int expected) {
            assertThat(integerOf(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheNumberIsNegativeAndBelowMinusOne {

        @ParameterizedTest(name = "Int({0}) is {1}")
        @CsvSource({ "-5.0, -5", "-5.1, -6", "-42.7, -43", "-1.5, -2" })
        void itGoesDownToTheNextWholeNumber(double value, int expected) {
            assertThat(integerOf(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheNumberIsBetweenMinusOneAndZero {

        @ParameterizedTest(name = "Int({0}) is -1")
        @ValueSource(doubles = { -0.1, -0.5, -0.9 })
        void itGoesDownToMinusOne(double value) {
            assertThat(integerOf(value)).isEqualTo(-1);
        }
    }

    @Nested
    class WhenTheArgumentIsNoNumber {

        @Test
        void theRefusalNamesIntAndTheArgument() {
            assertThatThrownBy(() -> integerOf("seven")).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("Int").hasMessageContaining("seven");
        }
    }

    @Nested
    class WhenTheArgumentIsEmpty {

        @Test
        void theResultStaysEmpty() {
            assertThat(integerOf(null)).isNull();
        }
    }

    @Nested
    class WhenTheNumberHasNoWholeCounterpart {

        @ParameterizedTest(name = "Int({0}) is refused")
        @ValueSource(doubles = { 1.0e19, -1.0e19, Double.NaN, Double.NEGATIVE_INFINITY })
        void theConversionIsRefused(double value) {
            assertThatThrownBy(() -> integerOf(value)).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("Int");
        }
    }

    private static Integer integerOf(Object value) {
        Calc<?> argument = Calcs.answering(DoubleCalc.class, evaluator -> value);
        return new IntCalc(NumericType.INSTANCE, argument).evaluate(Evaluators.token());
    }
}
