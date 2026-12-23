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

/**
 * Three-argument Rank places an element the set does not hold where its value would be inserted among the
 * descending values of the set.
 *
 * <pre>
 * [Amount]  All Geo 150, North 30, South 120, A 10, B 20, C 30, D 40, E 50
 * [Gaps]    A 10, D 30, North 10, South 30; empty for B, C and E
 * </pre>
 */
class RankOfAnElementOutsideTheSetTest {

    private static final String ALL = "[Geo].[All Geo]";
    private static final String NORTH = "[Geo].[All Geo].[North]";
    private static final String A = "[Geo].[All Geo].[North].[A]";
    private static final String B = "[Geo].[All Geo].[North].[B]";
    private static final String C = "[Geo].[All Geo].[South].[C]";
    private static final String D = "[Geo].[All Geo].[South].[D]";
    private static final String E = "[Geo].[All Geo].[South].[E]";
    private static final String AMOUNT = "[Measures].[Amount]";
    private static final String GAPS = "[Measures].[Gaps]";
    private static final String X = "[Sparse].[All Sparse].[X]";
    private static final String PLACE = "[Measures].[Place]";

    @Nested
    class WhenTheSetHoldsValues {

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        void theInsertionPlaceAmongTheDescendingValuesComesBack(String situation, String expression, int expected) {
            thatExpr(expression).is(expected);
        }

        static Stream<Arguments> cases() {
            return Stream.of(
                    Arguments.of("a value above every value of the set",
                            "Rank(" + ALL + ", {" + A + ", " + B + "}, " + AMOUNT + ")", 1),
                    Arguments.of("a value below every value of the set",
                            "Rank(" + A + ", {" + B + "}, " + AMOUNT + ")", 2),
                    Arguments.of("a value equal to one in the set",
                            "Rank(" + NORTH + ", {" + C + ", " + D + "}, " + AMOUNT + ")", 2),
                    // found at the first place: the place is 1, not 0 (S6, the boundary of j < 0)
                    Arguments.of("a value equal to the largest of the set",
                            "Rank(" + NORTH + ", {" + C + ", " + A + "}, " + AMOUNT + ")", 1),
                    Arguments.of("an element without a value",
                            "Rank(" + B + ", {" + A + ", " + D + "}, " + GAPS + ")", 3),
                    Arguments.of("a pair above every value of the set",
                            "Rank((" + ALL + ", " + X + "), CrossJoin({" + A + ", " + B + "}, {" + X + "}), "
                                    + AMOUNT + ")",
                            1));
        }
    }

    @Nested
    class WhenTheSetOffersNoValueAtAll {

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        void theFirstPlaceComesBack(String situation, String expression) {
            thatExpr(expression).is(1);
        }

        static Stream<Arguments> cases() {
            return Stream.of(Arguments.of("a set written out empty", "Rank(" + A + ", {}, " + AMOUNT + ")"),
                    Arguments.of("a filter that keeps nothing",
                            "Rank(" + A + ", Filter({" + A + ", " + B + "}, 1 = 0), " + AMOUNT + ")"),
                    Arguments.of("a set whose elements all lack a value",
                            "Rank(" + B + ", {" + C + ", " + E + "}, " + GAPS + ")"));
        }
    }

    @Nested
    class WhenTheElementIsTheNullMember {

        /** Analysis Services answers 0, not an empty cell. */
        @Test
        void theRankIsZero() {
            assertThatMdx(rank("Rank(" + ALL + ".Parent, {" + A + ", " + B + "}, " + AMOUNT + ")")).succeeded()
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
