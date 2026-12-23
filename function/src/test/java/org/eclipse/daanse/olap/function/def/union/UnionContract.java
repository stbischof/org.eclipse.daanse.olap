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
package org.eclipse.daanse.olap.function.def.union;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.SYMBOL;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code Union(<Set1>, <Set2>[, ALL|DISTINCT])}: the union of
 * two sets.
 *
 * <p>The default is {@code DISTINCT}, which removes duplicates. {@code ALL} concatenates the two
 * sets and keeps duplicates; when one operand is empty it returns the other. {@code compileCall}
 * reads the flag and checks that both sets have compatible hierarchies.
 */
public final class UnionContract {

    private UnionContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Union")
            .signatures("<Set> Union(<Set>, <Set>, <Symbol>)")
            .returns(SET)
            .arity(2, 3)
            .reservedWords("ALL", "DISTINCT")

            .resolvesTo(UnionFunDef.class, SET, SET)
            .resolvesTo(UnionFunDef.class, SET, SET, SYMBOL)
            .resolvesWithCost(2, UnionFunDef.class, MEMBER, SET)   // Member -> Set
            .resolvesWithCost(1, UnionFunDef.class, LEVEL, SET)    // Level -> Set
            .rejects(DIMENSION, SET)   // Dimension does not convert to Set
            .rejects(SET)               // arity 1
            .rejects()                  // arity 0
            .rejects(SET, SET, STRING)  // String does not convert to Symbol
            .rejects(SET, SET, SYMBOL, SYMBOL)   // arity 4

            .autoEdgeCases()
            .edgeCaseMdx("both sets empty",     "Union({}, {})")
            .edgeCaseMdx("first set empty",     "Union({}, [Geo].Members)")
            .edgeCaseMdx("second set empty",    "Union([Geo].Members, {})")
            .edgeCaseMdx("default (DISTINCT)",  "Union([Geo].Members, [Geo].Members)")
            .edgeCaseMdx("explicit DISTINCT",   "Union([Geo].Members, [Geo].Members, DISTINCT)")
            // the parser cannot read ALL, so the formula is taken as a string literal;
            // see the known defect below
            .edgeCaseMdx("explicit ALL",        "Union([Geo].Members, [Geo].Members, ALL)")
            // PRE is reserved by Hierarchize, so it parses as a symbol.
            .edgeCaseMdx("symbol reserved by another function", "Union([Geo].Members, [Geo].Members, PRE)")

            .value("Count(Union([Geo].Members, [Geo].Members))",      "8")
            .value("Count(Union([Geo].Members, [Geo].Members, ALL))", "16")
            .value("Count(Union({}, [Geo].Members))",                    "8")
            .value("Count(Union([Geo].Members, {}))",                    "8")
            .value("SetToStr(Union({[Geo].[All Geo].[North]}, {[Geo].[All Geo].[South]}))", "{[Geo].[Geo].[North], [Geo].[Geo].[South]}")

            .dependsOn("Union([Geo].Members, [Geo].Members)")

            .resultStyle("Union([Geo].Members, [Geo].Members)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Union([Geo].Members, [Geo].Members)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Union([Geo].Members, [Geo].Members)")
            // ALL with an empty side: the answer must be a copy of the other side
            .independentMutableList("Union([Geo].Members, {}, ALL)")
            .independentMutableList("Union({}, [Geo].Members, ALL)")
            .independentMutableList("Union([Geo].Members, {}, DISTINCT)")

            .build();
}
