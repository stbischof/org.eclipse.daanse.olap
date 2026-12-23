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
package org.eclipse.daanse.olap.function.def.vba;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.function.TestCatalogExpressions.compile;
import static org.eclipse.daanse.olap.function.TestCatalogExpressions.thatExpr;

import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Called from MDX, each conversion gets its argument through and answers what the conversion itself answers. */
class ConversionsOverMdxTest {

    private static final String TOTAL = "[Measures].[Amount]";
    private static final String ONE_CITY = "([Geo].[All Geo].[North].[A], [Measures].[Amount])";

    @Nested
    class WhenTheArgumentIsANumber {

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({ "CInt(2.5), 2", "CInt(3.5), 4", "CInt(42.7), 43", "CByte(100), 100", "CDbl(42), 42",
                "Fix(-42.7), -42", "Int(-5.1), -6", "Int(5.9), 5" })
        void theNumberReachesTheConversion(String expression, double expected) {
            thatExpr(expression).is(expected);
        }

        @Test
        void aNumberApartFromZeroIsTrue() {
            thatExpr("CBool(1)").isTrue();
            thatExpr("CBool(0)").isFalse();
        }
    }

    @Nested
    class WhenTheArgumentIsAText {

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({ "CDbl(\"1.5\"), 1.5", "CDbl(\"-2.5\"), -2.5" })
        void theTextReachesTheConversion(String expression, double expected) {
            thatExpr(expression).is(expected);
        }

        @Test
        void aTextThatSpellsADateBecomesThatDate() {
            thatExpr("CDate(\"2024-03-05\")").is(LocalDateTime.of(2024, 3, 5, 0, 0));
        }

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({ "CInt(\"2\"), 2", "CInt(\"42.7\"), 43" })
        void cIntReadsItLikeVba(String expression, int expected) {
            thatExpr(expression).is(expected);
        }
    }

    @Nested
    class WhenTheArgumentIsATruthValue {

        @Test
        void aTruthValueComesBackUnchanged() {
            thatExpr("CBool(1 = 1)").isTrue();
            thatExpr("CBool(1 = 2)").isFalse();
        }
    }

    @Nested
    class WhenTheArgumentIsACellValue {

        @Test
        void theValueOfTheCellReachesCInt() {
            thatExpr("CInt(" + TOTAL + ")").is(150);
        }

        @ParameterizedTest(name = "{0} of the total is 150")
        @ValueSource(strings = { "CDbl", "Fix", "Int" })
        void theValueOfTheCellReachesEveryConversion(String function) {
            thatExpr(function + "(" + TOTAL + ")").is(150);
        }

        @Test
        void theValueOfTheCellReachesCByteAndCBool() {
            thatExpr("CByte(" + ONE_CITY + ")").is(10);
            thatExpr("CBool(" + TOTAL + ")").isTrue();
        }
    }

    @Nested
    class WhenTheCallIsOnlyCompiled {

        @Test
        void eachConversionCarriesTheTypeItDeclares() {
            assertThat(compile("CBool(1)").calc().getType()).isInstanceOf(BooleanType.class);
            assertThat(compile("CDate(\"2024-03-05\")").calc().getType()).isInstanceOf(DateTimeType.class);
            assertThat(compile("CDbl(42)").calc().getType()).isInstanceOf(NumericType.class);
            assertThat(compile("CInt(2.5)").calc().getType()).isInstanceOf(NumericType.class);
        }
    }
}
