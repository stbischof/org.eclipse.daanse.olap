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
package org.eclipse.daanse.olap.function.def.vba.fix;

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

/** Fix drops the fraction of a number towards zero, so a negative number keeps the neighbour above it. */
class FixCutsTowardsZeroTest {

    @Nested
    class WhenTheNumberHasAFraction {

        @ParameterizedTest(name = "Fix({0}) is {1}")
        @CsvSource({ "42.7, 42", "42.3, 42", "0.5, 0", "-0.5, 0", "-42.3, -42", "-42.7, -42", "-5.1, -5" })
        void theFractionFallsAwayTowardsZero(double value, int expected) {
            assertThat(fix(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheNumberIsAlreadyWhole {

        @ParameterizedTest(name = "Fix({0}) is {1}")
        @CsvSource({ "0.0, 0", "42.0, 42", "-42.0, -42" })
        void itComesBackUnchanged(double value, int expected) {
            assertThat(fix(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheArgumentIsEmpty {

        @Test
        void theResultStaysEmpty() {
            assertThat(fix(null)).isNull();
        }
    }

    @Nested
    class WhenTheArgumentIsNoNumber {

        @Test
        void theRefusalNamesFix() {
            assertThatThrownBy(() -> fix("seven")).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("Fix").hasMessageContaining("seven");
        }
    }

    @Nested
    class WhenTheNumberHasNoWholeCounterpart {

        @ParameterizedTest(name = "Fix({0}) is refused")
        @ValueSource(doubles = { 1.0e19, -1.0e19, Double.NaN, Double.POSITIVE_INFINITY })
        void theConversionIsRefused(double value) {
            assertThatThrownBy(() -> fix(value)).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("Fix");
        }
    }

    private static Integer fix(Object value) {
        Calc<?> argument = Calcs.answering(DoubleCalc.class, evaluator -> value);
        return new FixCalc(NumericType.INSTANCE, argument).evaluate(Evaluators.token());
    }
}
