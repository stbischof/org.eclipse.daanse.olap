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
package org.eclipse.daanse.olap.function.def.rank;

import static org.eclipse.daanse.olap.function.TestCatalogExpressions.thatExpr;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.stream.Stream;

import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.function.TestCatalogs;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Two-argument Rank matches a tuple only where every one of its members matches, and counts the first match. */
class RankOfATupleInASetTest {

    private static final String A = "[Geo].[All Geo].[North].[A]";
    private static final String B = "[Geo].[All Geo].[North].[B]";
    private static final String X = "[Sparse].[All Sparse].[X]";
    private static final String Y = "[Sparse].[All Sparse].[Y]";
    private static final String DEEPER = "[Sparse].[All Sparse].[X].[X1]";
    private static final String NOBODY = "[Sparse].[All Sparse].Parent";
    private static final String PLACE = "[Measures].[Place]";

    private static final String FOUR_PAIRS = "CrossJoin({" + A + ", " + B + "}, {" + X + ", " + Y + "})";
    private static final String TWO_PAIRS = "{(" + A + ", " + X + "), (" + B + ", " + Y + ")}";
    private static final String PAIR_TWICE = "{(" + B + ", " + X + "), (" + A + ", " + X + "), (" + B + ", " + X
            + ")}";

    @Nested
    class WhenTheSetHoldsPairs {

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        void onlyAMatchOfEveryMemberCounts(String situation, String expression, int expected) {
            thatExpr(expression).is(expected);
        }

        static Stream<Arguments> cases() {
            return Stream.of(
                    Arguments.of("a pair that opens the set", "Rank((" + A + ", " + X + "), " + FOUR_PAIRS + ")", 1),
                    Arguments.of("a pair in the middle of the set",
                            "Rank((" + B + ", " + X + "), " + FOUR_PAIRS + ")", 3),
                    Arguments.of("a pair repeated in the set", "Rank((" + B + ", " + X + "), " + PAIR_TWICE + ")", 1),
                    Arguments.of("a pair holding a member the set never holds",
                            "Rank((" + A + ", " + DEEPER + "), " + FOUR_PAIRS + ")", 0),
                    Arguments.of("a pair of members the set holds apart",
                            "Rank((" + A + ", " + Y + "), " + TWO_PAIRS + ")", 0));
        }
    }

    @Nested
    class WhenThePairHoldsTheNullMember {

        /** Analysis Services answers 0, not an empty cell. */
        @Test
        void theRankIsZero() {
            assertThatMdx(rank("Rank((" + A + ", " + NOBODY + "), " + FOUR_PAIRS + ")")).succeeded()
                    .cell(PLACE).hasValue(0);
        }
    }

    private static QueryOutcome rank(String expression) {
        return MdxRun.on(TestCatalogs.connection().orElseThrow())
                .mdx("WITH MEMBER " + PLACE + " AS " + Util.singleQuoteString(expression) + " SELECT {" + PLACE
                        + "} ON COLUMNS FROM [Test]")
                .execute();
    }
}
