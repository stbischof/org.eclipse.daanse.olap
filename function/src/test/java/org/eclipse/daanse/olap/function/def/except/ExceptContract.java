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
package org.eclipse.daanse.olap.function.def.except;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.SYMBOL;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * {@code Except(<Set1>, <Set2>[, ALL])} returns the members of {@code Set1} that are not in
 * {@code Set2}.
 *
 * <p>One overload. The {@code ALL} flag resolves but is never read
 * ({@code // todo: implement ALL}): duplicates in {@code Set1} are kept with or without it. The
 * calc depends on what its arguments depend on; constant sets make the call depend on nothing.
 */
public final class ExceptContract {

    private ExceptContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Except")
            .signatures("<Set> Except(<Set>, <Set>, <Symbol>)")
            .returns(SET)
            .arity(2, 3)
            .reservedWords("ALL")

            .resolvesTo(ExceptFunDef.class, SET, SET)
            .resolvesTo(ExceptFunDef.class, SET, SET, SYMBOL)
            .resolvesWithCost(2, ExceptFunDef.class, MEMBER, SET)   // Member -> Set
            .resolvesWithCost(2, ExceptFunDef.class, SET, MEMBER)   // Member -> Set
            .resolvesWithCost(1, ExceptFunDef.class, LEVEL, SET)    // Level -> Set
            .rejects(SET)                      // arity 1, Set2 is required
            .rejects()                         // arity 0
            .rejects(SET, STRING)              // String does not convert to Set
            .rejects(SET, SET, STRING)         // third arg must be the ALL symbol
            .rejects(SET, SET, SYMBOL, SYMBOL) // arity 4

            .autoEdgeCases()
            .edgeCaseMdx("empty first set",            "Except({}, [Geo].Members)")
            .edgeCaseMdx("empty second set",           "Except([Geo].Members, {})")
            .edgeCaseMdx("no overlap",                 "Except([Geo].Members, {[Measures].[Amount]})")
            .edgeCaseMdx("full overlap",                "Except([Geo].Members, [Geo].Members)")
            .edgeCaseMdx("with ALL flag",                "Except([Geo].Members, {[Geo].[All Geo].[North]}, ALL)")
            // RECURSIVE is reserved by DrilldownMember and reserved words are global, so it
            // parses as a symbol. ExceptFunDef never reads its third argument.
            .edgeCaseMdx("symbol reserved by another function",
                         "Except([Geo].Members, {[Geo].[All Geo].[North]}, RECURSIVE)")

            .value("Count(Except([Geo].Members, {[Geo].[All Geo].[North]}))", "7")
            .value("SetToStr(Except([Geo].Members, {[Geo].[All Geo].[North]}))", "{[Geo].[Geo].[All Geo], [Geo].[Geo].[North].[A], "
                            + "[Geo].[Geo].[North].[B], [Geo].[Geo].[South], "
                            + "[Geo].[Geo].[South].[C], [Geo].[Geo].[South].[D], "
                            + "[Geo].[Geo].[South].[E]}")
            .value("Count(Except([Geo].Members, [Geo].Members))", "0")
            .value("Count(Except({}, [Geo].Members))", "0")
            .value("Count(Except([Geo].Members, {}))", "8")

            .dependsOn("Except([Geo].Members, {[Geo].[All Geo].[North]})")
            .dependsOn("Except([Geo].Members, {[Measures].[Amount]})")

            .resultStyle("Except([Geo].Members, {[Geo].[All Geo].[North]})", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Except([Geo].Members, {[Geo].[All Geo].[North]})", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Except([Geo].Members, {[Geo].[All Geo].[North]})")
            // an empty side: the answer must still be a copy, not the input list
            .independentMutableList("Except([Geo].Members, {})")
            .independentMutableList("Except({}, [Geo].Members)")

            .build();
}
