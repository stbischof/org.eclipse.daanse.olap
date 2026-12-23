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

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.function.TestCatalogs;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Three-argument Rank of a single member over a set of pairs, where the set and the element counted in it are of
 * different widths.
 *
 * <pre>
 * The ranked element   [Geo].[North].[A]            [Amount] 10
 * The set              CrossJoin({A, B}, {Amount})  [Amount] 10 and 20
 * </pre>
 */
class RankOfAMemberOverASetOfPairsTest {

    private static final String A = "[Geo].[All Geo].[North].[A]";
    private static final String B = "[Geo].[All Geo].[North].[B]";
    private static final String AMOUNT = "[Measures].[Amount]";
    private static final String PLACE = "[Measures].[Place]";
    private static final String PAIRS = "CrossJoin({" + A + ", " + B + "}, {" + AMOUNT + "})";

    @Nested
    class WhenTheSetHoldsPairsButTheRankedElementIsASingleMember {

        @Test
        /** By the first column, as the two-argument form; A holds 10 and B 20, so A is second. */
        void theMemberIsRankedByTheFirstColumnOfThePairs() {
            assertThatMdx(rank("Rank(" + A + ", " + PAIRS + ", " + AMOUNT + ")")).succeeded().cell(PLACE)
                    .hasValue(2);
            assertThatMdx(rank("Rank(" + B + ", " + PAIRS + ", " + AMOUNT + ")")).succeeded().cell(PLACE).hasValue(1);
        }
    }

    private static QueryOutcome rank(String expression) {
        return MdxRun.on(TestCatalogs.connection().orElseThrow())
                .mdx("WITH MEMBER " + PLACE + " AS " + Util.singleQuoteString(expression) + " SELECT {" + PLACE
                        + "} ON COLUMNS FROM [Test]")
                .execute();
    }
}
