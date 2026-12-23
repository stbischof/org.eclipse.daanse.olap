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
package org.eclipse.daanse.olap.function.def.vba.cbool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Evaluators;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** CBool answers true for everything VBA counts as different from zero, and false only for zero itself. */
class CBoolReadsLikeVbaTest {

    @Nested
    class WhenTheArgumentIsAWholeNumber {

        @ParameterizedTest(name = "CBool({0}) is true")
        @ValueSource(doubles = { 1.0, -1.0, 5.0, -5.0 })
        void everyNumberApartFromZeroIsTrue(double value) {
            assertThat(cBool(value)).isTrue();
        }

        @ParameterizedTest(name = "CBool({0}) is false")
        @ValueSource(doubles = { 0.0, -0.0 })
        void zeroIsFalse(double value) {
            assertThat(cBool(value)).isFalse();
        }
    }

    @Nested
    class WhenTheArgumentIsAFraction {

        @ParameterizedTest(name = "CBool({0}) is true")
        @ValueSource(doubles = { 0.4, -0.4, 0.5, -0.5 })
        void aFractionApartFromZeroIsTrue(double value) {
            assertThat(cBool(value)).isTrue();
        }
    }

    @Nested
    class WhenTheArgumentIsATruthValue {

        @ParameterizedTest(name = "CBool({0}) is {0}")
        @ValueSource(booleans = { true, false })
        void itComesBackUnchanged(boolean value) {
            assertThat(cBool(value)).isEqualTo(value);
        }
    }

    @Nested
    class WhenTheArgumentIsATextThatSpellsANumber {

        @ParameterizedTest(name = "CBool('{0}') is {1}")
        @CsvSource({ "5, true", "-5, true", "0, false" })
        void itIsReadLikeThatNumber(String value, boolean expected) {
            assertThat(cBool(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheArgumentIsATextThatSpellsATruthValue {

        @ParameterizedTest(name = "CBool('{0}') is {1}")
        @CsvSource({ "True, true", "true, true", "TRUE, true", "False, false", "false, false", "FALSE, false" })
        void itIsReadAsThatTruthValue(String value, boolean expected) {
            assertThat(cBool(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheArgumentIsEmpty {

        @Test
        void theResultStaysEmpty() {
            assertThat(cBool(null)).isNull();
        }
    }

    @Nested
    class WhenTheTextIsNeitherNumberNorTruthValue {

        @Test
        void theConversionIsRefused() {
            assertThatThrownBy(() -> cBool("yes please")).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("CBool").hasMessageContaining("yes please");
        }
    }

    private static Boolean cBool(Object value) {
        Calc<?> argument = Calcs.answering(DoubleCalc.class, evaluator -> value);
        return new CBoolCalc(BooleanType.INSTANCE, argument).evaluate(Evaluators.token());
    }
}
