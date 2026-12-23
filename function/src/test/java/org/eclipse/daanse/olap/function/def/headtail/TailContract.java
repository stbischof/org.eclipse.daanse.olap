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
package org.eclipse.daanse.olap.function.def.headtail;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code Tail}: {@code Tail(<Set>[, <Count>])} returns the last
 * Count tuples of the set in their natural order; Count defaults to 1.
 *
 * <p>A NULL, zero or negative count yields the empty set; a count beyond the end yields the whole set.
 */
public final class TailContract {

    private TailContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Tail")
            .signatures("<Set> Tail(<Set>, <Numeric Expression>)")
            .returns(SET)
            .arity(1, 2)                          // the second parameter is optional

            .resolvesTo(HeadTailFunDef.class, SET)
            .resolvesTo(HeadTailFunDef.class, SET, NUMERIC)
            .resolvesTo(HeadTailFunDef.class, SET, INTEGER)
            .resolvesWithCost(2, HeadTailFunDef.class, MEMBER, NUMERIC)   // Member -> Set
            .rejects(NUMERIC, SET)            // Numeric does not convert to Set
            .rejects(SET, NUMERIC, NUMERIC)   // arity 3
            .rejects()                        // arity 0

            .autoEdgeCases()
            .edgeCaseMdx("empty set",           "Tail({}, 2)")
            .edgeCaseMdx("empty set, no count", "Tail({})")
            .edgeCaseMdx("count zero",          "Tail([Geo].Members, 0)")
            .edgeCaseMdx("count one",           "Tail([Geo].Members, 1)")
            .edgeCaseMdx("count negative",      "Tail([Geo].Members, -1)")
            .edgeCaseMdx("count beyond end",    "Tail([Geo].Members, 1000)")
            .edgeCaseMdx("count MAX_VALUE",     "Tail([Geo].Members, 2147483647)")
            .edgeCaseMdx("count MIN_VALUE",     "Tail([Geo].Members, -2147483648)")
            // a NULL count is treated like count <= 0: empty result
            .edgeCaseMdx("count NULL",          "Tail([Geo].Members, NULL)")

            .value("SetToStr(Tail([Geo].Members, 1))", "{[Geo].[Geo].[South].[E]}")
            .value("SetToStr(Tail([Geo].Members))",    "{[Geo].[Geo].[South].[E]}")   // default count is 1
            .value("Count(Tail([Geo].Members, 0))",    "0")
            .value("Count(Tail({}, 5))",                  "0")
            .value("Count(Tail([Geo].Members, 1000))", "8")
            .value("Count(Tail([Geo].Members, NULL))", "0")

            // a hierarchy's members and a literal count depend on nothing
            .dependsOn("Tail([Geo].Members, 2)")
            // a fixed member depends on every hierarchy except its own
            .doesNotDependOn("Tail([Geo].Members, [Measures].[Amount])", "[Measures]")

            .resultStyle("Tail([Geo].Members, 2)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Tail([Geo].Members, 2)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Tail([Geo].Members, 2)")
            .independentMutableList("Tail(Order([Geo].Members, [Measures].[Amount]), 1)")
            // n at or above the size: the whole set, still a copy
            .independentMutableList("Tail([Geo].Members, 8)")
            .independentMutableList("Tail([Geo].Members, 100)")
            .build();
}
