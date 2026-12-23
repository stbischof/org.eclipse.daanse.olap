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

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.function.TestCatalogs;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Two-argument Rank answers where a member sits in a set, counting from one and in the order the set has. */
class RankOfAMemberInASetTest {

    private static final String A = "[Geo].[All Geo].[North].[A]";
    private static final String B = "[Geo].[All Geo].[North].[B]";
    private static final String C = "[Geo].[All Geo].[South].[C]";
    private static final String NOBODY = "[Geo].[All Geo].Parent";
    private static final String B_A_B = "{" + B + ", " + A + ", " + B + "}";

    @Nested
    class WhenTheSetIsWrittenOut {

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        void thePositionOfTheFirstOccurrenceComesBack(String situation, String expression, int expected) {
            thatExpr(expression).is(expected);
        }

        static Stream<Arguments> cases() {
            return Stream.of(
                    Arguments.of("a member that opens the set", "Rank(" + B + ", " + B_A_B + ")", 1),
                    Arguments.of("a member behind a repeated one", "Rank(" + A + ", " + B_A_B + ")", 2),
                    Arguments.of("a member the set does not hold", "Rank(" + C + ", " + B_A_B + ")", 0),
                    Arguments.of("a member and a set without members", "Rank(" + A + ", {})", 0));
        }
    }

    @Nested
    class WhenTheMemberIsTheNullMember {

        /** Analysis Services answers 0, not an empty cell. */
        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        void theRankIsZero(String situation, String expression) {
            thatExpr(expression).is(0);
        }

        static Stream<Arguments> cases() {
            return Stream.of(Arguments.of("a set with members", "Rank(" + NOBODY + ", {" + A + ", " + B + "})"),
                    Arguments.of("a set without members", "Rank(" + NOBODY + ", {})"));
        }
    }

    @Nested
    class WhenTheSetIsANamedSetSortedByAValue {

        @Test
        void theRankFollowsThatSortAndNotTheDeclarationOrder() {
            Connection connection = TestCatalogs.connection().orElseThrow();
            String mdx = "WITH SET [ByAmount] AS 'Order({" + A + ", " + B + ", " + C
                    + "}, [Measures].[Amount], BDESC)'"
                    + " MEMBER [Measures].[Place] AS 'Rank(" + A + ", [ByAmount])'"
                    + " MEMBER [Measures].[Runner] AS 'Rank(" + B + ", [ByAmount])'"
                    + " SELECT {[Measures].[Place], [Measures].[Runner]} ON COLUMNS FROM [Test]";
            assertThatMdx(MdxRun.on(connection).mdx(mdx).execute()).succeeded()
                    .cell("[Measures].[Place]").hasValue(3);
            assertThatMdx(MdxRun.on(connection).mdx(mdx).execute()).succeeded()
                    .cell("[Measures].[Runner]").hasValue(2);
        }
    }
}
