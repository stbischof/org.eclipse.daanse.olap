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
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A text Cast cannot read makes an error cell that names the target type, and a target type it does not know
 * is refused outright.
 *
 * <pre>
 * Store          Amount
 * └─ Berlin        10
 * </pre>
 */
class CastRefusesWhatItCannotReachTest {

    private static final String ANSWER = "[Measures].[Answer]";

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 10).add());

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(SHOP);

    @Nested
    class WhenTheTextIsNoWholeNumber {

        @ParameterizedTest(name = "{0} is an error cell")
        @ValueSource(strings = { "Cast(\"2.5\" AS Integer)", "Cast(\"abc\" AS Integer)" })
        void theCellCarriesTheErrorAndNamesTheTargetType(String expression, Connection connection) {
            assertThatMdx(answerOf(connection, expression)).succeeded().cell(ANSWER).isError()
                    .hasErrorContaining("Integer");
        }
    }

    @Nested
    class WhenTheTargetTypeIsUnknown {

        @Disabled("Expected: an unknown target type is refused while the query is resolved, with a message that"
                + " names the word that was written and every type Cast accepts, String, Numeric, Integer and"
                + " Boolean. Today: Cast is handed a target type only for a word the query language already"
                + " holds as a reserved word; every other word is read as an identifier and looked up in the"
                + " cube, so the query fails with \"MDX object 'DateTime' not found in cube\", which says"
                + " nothing about Cast. The refusal that names the types is written and is reached for a"
                + " reserved word, but no word Cast does not accept is reserved.")
        @ParameterizedTest(name = "{0} is refused")
        @ValueSource(strings = { "Cast(1 AS DateTime)", "Cast(1 AS Something)" })
        void theRefusalNamesTheTypesThatAreAccepted(String expression, Connection connection) {
            assertThatMdx(answerOf(connection, expression)).failed().withMessageContaining("Boolean");
        }
    }

    @Nested
    class WhenTheTargetTypeIsANumber {

        @Disabled("Expected: a number where a target type belongs is refused, with a message that says what was"
                + " expected there. Today: the parser cannot read the expression, says so on the side, and"
                + " hands the unread text on as a text value, so the cell shows the query text \"Cast(1 AS 2)\""
                + " as if that were the answer.")
        @Test
        void theRefusalSaysWhatBelongsThere(Connection connection) {
            assertThatMdx(answerOf(connection, "Cast(1 AS 2)")).failed().withMessageContaining("Cast");
        }
    }

    private static QueryOutcome answerOf(Connection connection, String expression) {
        return MdxRun.on(connection).mdx("WITH MEMBER " + ANSWER + " AS '" + expression + "' SELECT {" + ANSWER
                + "} ON COLUMNS FROM [Sales]").execute();
    }
}
