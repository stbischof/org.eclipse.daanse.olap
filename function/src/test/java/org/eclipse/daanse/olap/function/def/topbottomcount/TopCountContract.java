/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena - initial
 */
package org.eclipse.daanse.olap.function.def.topbottomcount;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code TopCount(<Set>, <Count>[, <Numeric Expression>])}:
 * the {@code Count} tuples with the largest value of the expression, in descending order.
 * Without an expression the set keeps its natural order and its first {@code Count} tuples are
 * taken. Shares {@code TopBottomCountFunDef} with {@link BottomCountContract}.
 *
 * <p>A {@code NULL}, zero or negative count gives the empty set; a count beyond the end gives
 * the whole set.
 */
public final class TopCountContract {

    private TopCountContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("TopCount")
            .signatures("<Set> TopCount(<Set>, <Numeric Expression>, <Numeric Expression>)")
            .returns(SET)
            .arity(2, 3)                          // the third parameter is .asOptional()

            .resolvesTo(TopBottomCountFunDef.class, SET, NUMERIC)
            .resolvesTo(TopBottomCountFunDef.class, SET, NUMERIC, NUMERIC)
            .resolvesTo(TopBottomCountFunDef.class, SET, INTEGER)   // Integer -> Numeric, free
            .resolvesWithCost(2, TopBottomCountFunDef.class, MEMBER, NUMERIC)   // Member -> Set
            .rejects(NUMERIC, SET)
            .rejects(SET)                          // count is required, not optional
            .rejects(SET, NUMERIC, NUMERIC, NUMERIC)   // arity 4
            .rejects()                             // arity 0

            .autoEdgeCases()
            .edgeCaseMdx("empty set",              "TopCount({}, 2)")
            .edgeCaseMdx("count zero",              "TopCount([Geo].Members, 0)")
            .edgeCaseMdx("count one",               "TopCount([Geo].Members, 1)")
            .edgeCaseMdx("count negative",          "TopCount([Geo].Members, -1)")
            .edgeCaseMdx("count beyond end",        "TopCount([Geo].Members, 1000)")
            // list.size() <= n returns the whole list before subList is reached
            .edgeCaseMdx("count MAX_VALUE",         "TopCount([Geo].Members, 2147483647)")
            .edgeCaseMdx("count MIN_VALUE",         "TopCount([Geo].Members, -2147483648)")
            .edgeCaseMdx("count NULL",              "TopCount([Geo].Members, NULL)")
            .edgeCaseMdx("with order expression",   "TopCount([Geo].Members, 1, [Measures].[Amount])")

            // without an order expression: the head of the natural order
            .value("SetToStr(TopCount([Geo].Members, 1))", "{[Geo].[Geo].[All Geo]}")
            .value("Count(TopCount([Geo].Members, 0))",    "0")
            .value("Count(TopCount({}, 5))",                  "0")
            .value("Count(TopCount([Geo].Members, 1000))", "8")
            .value("Count(TopCount([Geo].Members, 1, [Measures].[Amount]))", "1")
            // NULL, zero and a negative count give the empty set
            .value("Count(TopCount([Geo].Members, NULL))", "0")
            .value("Count(TopCount([Geo].Members, 0))", "0")
            .value("Count(TopCount([Geo].Members, -1))", "0")
            .value("Count(TopCount([Geo].Members, -2147483648))", "0")


            .dependsOn("TopCount([Geo].Members, 2)")
            .doesNotDependOn("TopCount([Geo].Members, 1, [Measures].[Amount])",
                       "[Geo].[Geo]", "[Measures]")

            .resultStyle("TopCount([Geo].Members, 2)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("TopCount([Geo].Members, 2)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("TopCount([Geo].Members, 2)")
            .independentMutableList("TopCount([Geo].Members, 1, [Measures].[Amount])")
            .build();
}
