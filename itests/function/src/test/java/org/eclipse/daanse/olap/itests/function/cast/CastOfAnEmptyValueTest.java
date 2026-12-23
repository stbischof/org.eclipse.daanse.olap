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
import org.junit.jupiter.params.provider.ValueSource;

/**
 * An empty value stays empty through Cast and through the conversion that reads its answer.
 *
 * <pre>
 * Store          Amount
 * └─ Berlin        10
 * </pre>
 */
class CastOfAnEmptyValueTest {

    private static final String ANSWER = "[Measures].[Answer]";
    private static final String EMPTY_NUMBER = "Cast(NULL AS Numeric)";

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 10).add());

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(SHOP);

    @Nested
    class WhenTheTargetTypeIsKnownToTheParser {

        @ParameterizedTest(name = "{0} is empty")
        @ValueSource(strings = { "Cast(NULL AS String)", "Cast(NULL AS Numeric)" })
        void theResultStaysEmpty(String expression, Connection connection) {
            assertThatMdx(answerOf(connection, expression)).succeeded().cell(ANSWER).isEmpty();
        }
    }

    @Nested
    class WhenTheTargetTypeIsAWholeNumber {

        @Test
        void theResultStaysEmpty(Connection connection) {
            assertThatMdx(answerOf(connection, "Cast(NULL AS Integer)")).succeeded().cell(ANSWER).isEmpty();
        }
    }

    @Nested
    class WhenTheTargetTypeIsATruthValue {

        /**
         * A truth value has no empty of its own: until the language tells true, false and unknown
         * apart, nothing reads as untrue. This is the one place where an empty value does not stay
         * empty, and it is a simplification, not a meaning.
         */
        @Test
        void theResultIsUntrue(Connection connection) {
            assertThatMdx(answerOf(connection, "Cast(NULL AS Boolean)")).succeeded().cell(ANSWER)
                    .hasValue(false);
        }
    }

    @Nested
    class WhenAConversionReadsTheEmptyAnswerOfACast {

        @Test
        void cDblLeavesItEmpty(Connection connection) {
            assertThatMdx(answerOf(connection, "CDbl(" + EMPTY_NUMBER + ")")).succeeded().cell(ANSWER).isEmpty();
        }

        @ParameterizedTest(name = "{0} of an empty value is empty")
        @ValueSource(strings = { "Fix", "Int" })
        void theConversionLeavesItEmpty(String function, Connection connection) {
            assertThatMdx(answerOf(connection, function + "(" + EMPTY_NUMBER + ")")).succeeded().cell(ANSWER)
                    .isEmpty();
        }
    }

    private static QueryOutcome answerOf(Connection connection, String expression) {
        return MdxRun.on(connection).mdx("WITH MEMBER " + ANSWER + " AS '" + expression + "' SELECT {" + ANSWER
                + "} ON COLUMNS FROM [Sales]").execute();
    }
}
