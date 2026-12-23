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
package org.eclipse.daanse.olap.function.def.topbottompercentsum;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code TopPercent(<Set>, <Percentage>, <Numeric
 * Expression>)}: sorts the set descending by the expression and keeps the first tuples whose
 * cumulative share of the total reaches the percentage. The value expression is required.
 *
 * <p>The mirror image of {@link BottomPercentContract}; only the sort direction differs. A target
 * of {@code 0} or below, or {@code NULL}, gives the empty set. A cumulative percentage never
 * exceeds 100, so a larger target keeps every member.
 */
public final class TopPercentContract {

    private TopPercentContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("TopPercent")
            .signatures("<Set> TopPercent(<Set>, <Numeric Expression>, <Numeric Expression>)")
            .returns(SET)
            .arity(3, 3)                          // unlike TopCount, the value expression is required

            .resolvesTo(TopBottomPercentSumFunDef.class, SET, NUMERIC, NUMERIC)
            .resolvesTo(TopBottomPercentSumFunDef.class, SET, INTEGER, NUMERIC)   // Integer -> Numeric, free
            .resolvesWithCost(2, TopBottomPercentSumFunDef.class, MEMBER, NUMERIC, NUMERIC)   // Member -> Set
            .rejects(NUMERIC, SET, NUMERIC)
            .rejects(SET, NUMERIC)                 // the value expression is required, not optional
            .rejects(SET, NUMERIC, NUMERIC, NUMERIC)   // arity 4
            .rejects()                             // arity 0

            .autoEdgeCases()
            .edgeCaseMdx("empty set",              "TopPercent({}, 50, [Measures].[Amount])")
            .edgeCaseMdx("target zero",             "TopPercent([Geo].Members, 0, [Measures].[Amount])")
            .edgeCaseMdx("target -1",               "TopPercent([Geo].Members, -1, [Measures].[Amount])")
            .edgeCaseMdx("target negative",         "TopPercent([Geo].Members, -10, [Measures].[Amount])")
            .edgeCaseMdx("target fractional",       "TopPercent([Geo].Members, 0.5, [Measures].[Amount])")
            .edgeCaseMdx("target beyond 100",       "TopPercent([Geo].Members, 1000, [Measures].[Amount])")
            .edgeCaseMdx("target 1E308",            "TopPercent([Geo].Members, 1E308, [Measures].[Amount])")
            .edgeCaseMdx("target NULL",             "TopPercent([Geo].Members, NULL, [Measures].[Amount])")
            .edgeCaseMdx("value expression zero",       "TopPercent([Geo].Members, 50, 0)")
            .edgeCaseMdx("value expression negative",   "TopPercent([Geo].Members, 50, -1)")
            .edgeCaseMdx("value expression fractional", "TopPercent([Geo].Members, 50, 0.5)")
            .edgeCaseMdx("value expression 1E308",      "TopPercent([Geo].Members, 50, 1E308)")
            .edgeCaseMdx("value expression NULL",   "TopPercent([Geo].Members, 50, NULL)")

            // the running total starts at 0 and is compared with the target before each member is
            // added, so a target <= 0 (NULL counts as 0) gives the empty set whatever the data
            .value("Count(TopPercent([Geo].Members, 0, [Measures].[Amount]))",    "0")
            .value("Count(TopPercent([Geo].Members, -1, [Measures].[Amount]))",   "0")
            .value("Count(TopPercent([Geo].Members, -10, [Measures].[Amount]))",  "0")
            .value("Count(TopPercent([Geo].Members, NULL, [Measures].[Amount]))", "0")
            .value("Count(TopPercent({}, 50, [Measures].[Amount]))",                 "0")
            // the values count as their share of the total: E is 33.3 %, E and D 60 % (SSAS: ftop*.xml)
            .value("Generate(TopPercent(Descendants([Geo].[All Geo], 2), 50, [Measures].[Amount]), [Geo].CurrentMember.Name, \",\")", "E,D")
            .value("Generate(TopPercent(Descendants([Geo].[All Geo], 2), 33.3, [Measures].[Amount]), [Geo].CurrentMember.Name, \",\")", "E")
            // every value NULL: the first member of the set, as SSAS answers
            .value("Generate(TopPercent({[Geo].[All Geo].[North].[B], [Geo].[All Geo].[South].[C], [Geo].[All Geo].[South].[E]}, 50, [Measures].[Gaps]), [Geo].CurrentMember.Name, \",\")", "B")
            .value("Count(TopPercent([Geo].Members, 1000, [Measures].[Amount]))", "8")

            .doesNotDependOn("TopPercent([Geo].Members, 50, [Measures].[Amount])",
                       "[Geo].[Geo]", "[Measures]")
            .dependsOn("TopPercent([Geo].Members, 50, 1)")

            .resultStyle("TopPercent([Geo].Members, 50, [Measures].[Amount])",
                         ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("TopPercent([Geo].Members, 50, [Measures].[Amount])",
                         ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("TopPercent([Geo].Members, 50, [Measures].[Amount])")
            .build();
}
