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
package org.eclipse.daanse.olap.itests.function.parameter;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A parameter whose default is written in another type is cast to the type of the parameter.
 *
 * <pre>
 * Store          Amount
 * └─ Berlin        10
 * </pre>
 */
class ParameterDefaultIsCastToItsTypeTest {

    private static final String ANSWER = "[Measures].[Answer]";

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 10).add());

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(SHOP);

    @Nested
    class WhenTheParameterIsANumber {

        @Test
        void itsDefaultIsTheValueOfTheParameter(Connection connection) {
            assertThatMdx(answerOf(connection, "Parameter(\"n\", NUMERIC, 5)")).succeeded().cell(ANSWER)
                    .hasValue(5.0);
        }

        @Test
        void aValueSetToNothingLeavesTheCellEmptyInsteadOfShowingTheDefault(Connection connection) {
            Query query = connection.parseQuery(measureOf("Parameter(\"n\", NUMERIC, 5)"));
            query.setParameter("n", null);
            assertThatMdx(connection.execute(query)).cell(ANSWER).isEmpty();
        }
    }

    @Nested
    class WhenTheParameterIsATruthValue {

        @Disabled("Expected: a default of another type is cast to the type of the parameter, so"
                + " Parameter(\"p\", BOOLEAN, 1) answers true, the number 1 being different from zero."
                + " Today: BOOLEAN reaches Parameter as a type word, but Parameter takes only NUMERIC and"
                + " STRING, so the query fails while it is parsed with \"Invalid type for parameter 'p';"
                + " expecting NUMERIC, STRING or a hierarchy\". Whether Parameter should take more types is"
                + " a question of its own.")
        @Test
        void aNumberAsItsDefaultIsReadAsATruthValue(Connection connection) {
            assertThatMdx(answerOf(connection, "Parameter(\"p\", BOOLEAN, 1)")).succeeded().cell(ANSWER)
                    .hasValue(Boolean.TRUE);
        }
    }

    @Nested
    class WhenTheParameterIsADate {

        @Disabled("Expected: a default of another type is cast to the type of the parameter, so"
                + " Parameter(\"d\", DATETIME, \"2024-03-05\") answers that day."
                + " Today: DATETIME never reaches the parser as a type word, only NUMERIC and STRING do, so the"
                + " word is looked up as a member of the cube and the query fails while it is parsed with"
                + " \"MDX object 'DATETIME' not found in cube\".")
        @Test
        void aTextAsItsDefaultIsReadAsADate(Connection connection) {
            assertThatMdx(answerOf(connection, "Parameter(\"d\", DATETIME, \"2024-03-05\")")).succeeded()
                    .cell(ANSWER).isNotEmpty();
        }
    }

    private static QueryOutcome answerOf(Connection connection, String expression) {
        return MdxRun.on(connection).mdx(measureOf(expression)).execute();
    }

    private static String measureOf(String expression) {
        return "WITH MEMBER " + ANSWER + " AS '" + expression + "' SELECT {" + ANSWER
                + "} ON COLUMNS FROM [Sales]";
    }
}
