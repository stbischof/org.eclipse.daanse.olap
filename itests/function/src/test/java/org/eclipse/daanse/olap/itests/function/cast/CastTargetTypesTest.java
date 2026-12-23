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
package org.eclipse.daanse.olap.itests.function.cast;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Cast answers a value of the target type it is named, whatever type the value comes from.
 *
 * <pre>
 * Store          Amount
 * ├─ Berlin        10
 * └─ Jena          20
 * the whole store  30
 * </pre>
 */
class CastTargetTypesTest {

    private static final String ANSWER = "[Measures].[Answer]";
    private static final String TOTAL = "[Measures].[Amount]";
    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(),
            store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 10).add()
                    .fact("Sales").at("Store", "Jena").value("Amount", 20).add());

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(SHOP);

    @Nested
    class WhenTheTargetTypeIsANumber {

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({ "Cast(2.5 AS Numeric), 2.5", "Cast(\"2.5\" AS Numeric), 2.5", "Cast(42 AS Numeric), 42.0",
                "Cast(-2.5 AS Numeric), -2.5", "Cast([Store].[Store].[Berlin] AS Numeric), 10.0" })
        void everySourceTypeReachesTheSameNumber(String expression, double expected, Connection connection) {
            assertThatMdx(answerOf(connection, expression)).succeeded().cell(ANSWER).hasValue(expected);
        }

        @Test
        void theWordForTheTypeBindsToTheWholeValueBeforeIt(Connection connection) {
            assertThatMdx(answerOf(connection, "Cast(1 + 2 AS Numeric)")).succeeded().cell(ANSWER).hasValue(3.0);
        }
    }

    @Nested
    class WhenTheTargetTypeIsAText {

        @Test
        void aFractionKeepsItsDigits(Connection connection) {
            assertThatMdx(answerOf(connection, "Cast(2.5 AS String)")).succeeded().cell(ANSWER).hasText("2.5");
        }

        @Test
        void aCellValueThatWentThroughAWholeNumberCarriesNoFraction(Connection connection) {
            assertThatMdx(answerOf(connection, "Cast(CInt(" + TOTAL + ") AS String)")).succeeded().cell(ANSWER)
                    .hasText("30");
        }

        /**
         * A decimal value carries its fraction however whole it reads; two whole numbers add up to a whole number, as
         * Analysis Services adds them, whose text has none.
         */
        @ParameterizedTest(name = "{0} is '{1}'")
        @CsvSource({ "Cast(1.0 + 2 AS String), 3.0", "Cast(42.0 AS String), 42.0",
                "Cast([Measures].[Amount] AS String), 30.0", "Cast(1 + 2 AS String), 3" })
        void aDecimalValueCarriesItsFraction(String expression, String expected, Connection connection) {
            assertThatMdx(answerOf(connection, expression)).succeeded().cell(ANSWER).hasText(expected);
        }

        /** A literal without a decimal point is an integer, as Analysis Services types it. */
        @Test
        void anIntegerLiteralCarriesNoFraction(Connection connection) {
            assertThatMdx(answerOf(connection, "Cast(42 AS String)")).succeeded().cell(ANSWER).hasText("42");
        }
    }

    @Nested
    class WhenTheTargetTypeIsAWholeNumber {

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({ "Cast(2.5 AS Integer), 2", "Cast(-2.5 AS Integer), -2", "Cast(\"42\" AS Integer), 42",
                "Cast([Measures].[Amount] AS Integer), 30" })
        void theFractionFallsAwayTowardsZero(String expression, int expected, Connection connection) {
            assertThatMdx(answerOf(connection, expression)).succeeded().cell(ANSWER).hasValue(expected);
        }
    }

    @Nested
    class WhenTheTargetTypeIsATruthValue {

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({ "Cast(1 AS Boolean), true", "Cast(-1 AS Boolean), true", "Cast(0 AS Boolean), false",
                "Cast(\"true\" AS Boolean), true", "Cast([Measures].[Amount] AS Boolean), true" })
        void everyValueApartFromZeroIsTrue(String expression, boolean expected, Connection connection) {
            assertThatMdx(answerOf(connection, expression)).succeeded().cell(ANSWER).hasValue(expected);
        }
    }

    @Nested
    class WhenATruthValueIsCastAgain {

        @ParameterizedTest(name = "{0} comes back")
        @ValueSource(strings = { "Cast(Cast(1 AS Boolean) AS String)", "Cast(Cast(0 AS Boolean) AS String)" })
        void itReadsAsTheWordForThatValue(String expression, Connection connection) {
            assertThatMdx(answerOf(connection, expression)).succeeded().cell(ANSWER)
                    .hasTextMatching("true|false");
        }
    }

    private static QueryOutcome answerOf(Connection connection, String expression) {
        return MdxRun.on(connection).mdx("WITH MEMBER " + ANSWER + " AS '" + expression + "' SELECT {" + ANSWER
                + "} ON COLUMNS FROM [Sales]").execute();
    }
}
