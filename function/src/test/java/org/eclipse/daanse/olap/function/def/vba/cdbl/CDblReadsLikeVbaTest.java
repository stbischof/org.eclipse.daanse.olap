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
package org.eclipse.daanse.olap.function.def.vba.cdbl;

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

/** CDbl carries every number over unchanged and reads a text that spells one, the way VBA does. */
class CDblReadsLikeVbaTest {

    @Nested
    class WhenTheArgumentIsANumber {

        @ParameterizedTest(name = "CDbl({0}) is {1}")
        @MethodSource
        void itBecomesThatNumber(Object value, double expected) {
            assertThat(cDbl(value)).isEqualTo(expected);
        }

        static Stream<Arguments> itBecomesThatNumber() {
            return Stream.of(Arguments.of(Integer.valueOf(42), 42.0), Arguments.of(Double.valueOf(42.7), 42.7),
                    Arguments.of(Long.valueOf(-5L), -5.0), Arguments.of(new BigDecimal("1.5"), 1.5));
        }
    }

    @Nested
    class WhenTheArgumentIsATextInNumberShape {

        @ParameterizedTest(name = "CDbl('{0}') is {1}")
        @CsvSource({ "1.5, 1.5", "-2.5, -2.5", "42, 42.0", "1.5e3, 1500.0", "-1.5E-3, -0.0015" })
        void theNumberItSpellsComesBack(String value, double expected) {
            assertThat(cDbl(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheArgumentIsEmpty {

        @Test
        void theResultStaysEmpty() {
            assertThat(cDbl(null)).isNull();
        }
    }

    @Nested
    class WhenTheArgumentIsATruthValue {

        @ParameterizedTest(name = "CDbl({0}) is {1}")
        @CsvSource({ "true, -1.0", "false, 0.0" })
        void itBecomesTheNumberVbaGivesIt(boolean value, double expected) {
            assertThat(cDbl(value)).isEqualTo(expected);
        }
    }

    @Nested
    class WhenTheTextSpellsNoNumber {

        @Test
        void theConversionIsRefused() {
            assertThatThrownBy(() -> cDbl("half past three")).isInstanceOf(OlapRuntimeException.class)
                    .hasMessageContaining("CDbl").hasMessageContaining("half past three");
        }
    }

    private static Double cDbl(Object value) {
        Calc<?> argument = Calcs.answering(DoubleCalc.class, evaluator -> value);
        return new CDblCalc(NumericType.INSTANCE, argument).evaluate(Evaluators.inLocale(Locale.US));
    }
}
