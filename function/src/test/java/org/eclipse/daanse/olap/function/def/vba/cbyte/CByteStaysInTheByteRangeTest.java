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
package org.eclipse.daanse.olap.function.def.vba.cbyte;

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

/** CByte answers a number from 0 to 255 and refuses everything outside that range, as VBA does. */
class CByteStaysInTheByteRangeTest {

    @Nested
    class WhenTheNumberIsSmall {

        @ParameterizedTest(name = "CByte({0}) is {1}")
        @CsvSource({ "0.0, 0", "1.0, 1", "100.0, 100", "127.0, 127" })
        void itComesBackUnchanged(double value, int expected) {
            assertThat(cByteAsNumber(value)).isEqualTo(expected);
        }

        @ParameterizedTest(name = "CByte({0}) is {1}")
        @CsvSource({ "2.5, 2", "3.5, 4", "0.4, 0" })
        void aHalfGoesToTheEvenNeighbour(double value, int expected) {
            assertThat(cByteAsNumber(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheNumberIsAboveWhatASignedByteHolds {

        @ParameterizedTest(name = "CByte({0}) is {1}")
        @CsvSource({ "128.0, 128", "200.0, 200", "255.0, 255" })
        void itComesBackUnchanged(double value, int expected) {
            assertThat(cByteAsNumber(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheNumberIsOutsideZeroToTwoHundredFiftyFive {

        @ParameterizedTest(name = "CByte({0}) is refused")
        @ValueSource(doubles = { 300.0, 1000.0, -1.0, -200.0 })
        void theConversionIsRefused(double value) {
            assertThatThrownBy(() -> cByteAsNumber(value)).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("CByte");
        }
    }

    @Nested
    class WhenTheArgumentIsATruthValue {

        @Test
        void theConversionIsRefused() {
            assertThatThrownBy(() -> cByteAsNumber(true)).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("CByte");
        }
    }

    @Nested
    class WhenTheArgumentIsEmpty {

        @Test
        void theResultStaysEmpty() {
            assertThat(cByteAsNumber(null)).isNull();
        }
    }

    private static Integer cByteAsNumber(Object value) {
        Calc<?> argument = Calcs.answering(DoubleCalc.class, evaluator -> value);
        return new CByteCalc(NumericType.INSTANCE, argument).evaluate(Evaluators.token());
    }
}
