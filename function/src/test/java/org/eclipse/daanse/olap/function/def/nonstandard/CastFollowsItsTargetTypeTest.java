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
package org.eclipse.daanse.olap.function.def.nonstandard;

import static org.eclipse.daanse.olap.function.TestCatalogExpressions.thatExpr;
import static org.eclipse.daanse.olap.function.TestCatalogExpressions.thatSet;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Cast answers a value of the type it is asked for, and says so when it cannot reach that type. */
class CastFollowsItsTargetTypeTest {

    private static final String THREE_LEAVES = "[Geo].[All Geo].[South].Children";
    @Nested
    class WhenTheTargetTypeIsANumber {

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({ "Cast(2.7 AS Numeric), 2.7", "Cast(\"2.5\" AS Numeric), 2.5", "Cast(42 AS Numeric), 42.0",
                "Cast(-2.5 AS Numeric), -2.5" })
        void theNumberComesThroughUnchanged(String expression, double expected) {
            thatExpr(expression).is(expected);
        }
    }

    @Nested
    class WhenTheTargetTypeIsAText {

        @Test
        void aFractionKeepsItsDigits() {
            thatExpr("Cast(2.5 AS String)").is("2.5");
        }

        /**
         * The text shows the value as it stands: a decimal number keeps its fraction however whole it reads -- a
         * literal with a decimal point, a sum with a decimal operand --, while two whole numbers calculate as a whole
         * number, as Analysis Services adds them, and its text has none. Trimming the fraction
         * away would be the text of a different value.
         */
        @ParameterizedTest(name = "{0} is '{1}'")
        @CsvSource({ "Cast(1.0 + 2 AS String), 3.0", "Cast(42.0 AS String), 42.0",
                "Cast(2.0 * 3 AS String), 6.0", "Cast(1 + 2 AS String), 3", "Cast(2 * 3 AS String), 6" })
        void aDecimalValueCarriesItsFraction(String expression, String expected) {
            thatExpr(expression).is(expected);
        }

        /**
         * A literal without a decimal point is an integer, as Analysis Services types it
         * and its text has no fraction.
         */
        @Test
        void anIntegerLiteralHasNoFraction() {
            thatExpr("Cast(42 AS String)").is("42");
        }
    }

    @Nested
    class WhenTheTargetTypeIsAWholeNumber {

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({ "Cast(2.7 AS Integer), 2", "Cast(-2.7 AS Integer), -2", "Cast(42 AS Integer), 42",
                "Cast(\"42\" AS Integer), 42" })
        void theFractionFallsAwayTowardsZero(String expression, int expected) {
            thatExpr(expression).is(expected);
        }
    }

    @Nested
    class WhenTheTargetTypeIsATruthValue {

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({ "Cast(1 AS Boolean), true", "Cast(0 AS Boolean), false", "Cast(\"true\" AS Boolean), true",
                "Cast(\"false\" AS Boolean), false" })
        void zeroIsFalseAndTheWordsAreReadAsWritten(String expression, boolean expected) {
            thatExpr(expression).is(expected);
        }

        @ParameterizedTest(name = "{0} is true")
        @ValueSource(strings = { "Cast(-1 AS Boolean)", "Cast(-0.5 AS Boolean)", "Cast(-42 AS Boolean)" })
        void everyNumberApartFromZeroIsTrue(String expression) {
            thatExpr(expression).isTrue();
        }
    }

    @Nested
    class WhenTheValueIsEmpty {

        @ParameterizedTest(name = "{0} is empty")
        @ValueSource(strings = { "Cast(NULL AS String)", "Cast(NULL AS Numeric)" })
        void theResultStaysEmpty(String expression) {
            thatExpr(expression).isNull();
        }
    }

    @Nested
    class WhenACastIsTheCountOfAnotherFunction {

        @Test
        void theCastIsAcceptedAsACount() {
            thatSet("Head(" + THREE_LEAVES + ", Cast(\"2\" AS Numeric))").hasSize(2);
        }

        @Test
        void aCastInsideACastIsAcceptedAsACount() {
            thatSet("Head(" + THREE_LEAVES + ", Cast(Cast(\"2\" AS Integer) AS Numeric))").hasSize(2);
        }
    }

    @Nested
    class WhenTheTargetTypeIsUnknown {

        @Disabled("Expected: an unknown target type is refused with a message that names every type Cast"
                + " accepts, String, Numeric, Integer and Boolean, so that the reader can pick one."
                + " Today: Cast is handed a target type only for a word the query language already holds as a"
                + " reserved word; every other word is read as an identifier and looked up in the cube, so the"
                + " query fails while it is validated with \"MDX object 'Something' not found in cube\", which"
                + " says nothing about Cast. The refusal that names the types is written and is reached for a"
                + " reserved word, but no word Cast does not accept is reserved.")
        @Test
        void theRefusalNamesEveryTypeThatIsAccepted() {
            thatExpr("Cast(1 AS Something)").fails().withMessageContaining("Something")
                    .withMessageContaining("Integer");
        }
    }
}
