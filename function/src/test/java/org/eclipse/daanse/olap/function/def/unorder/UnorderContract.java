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
package org.eclipse.daanse.olap.function.def.unorder;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code Unorder(<Set>)}: declares that the order of the set
 * does not matter. {@code UnorderFunDef.compileCall} compiles the argument itself and adds no
 * Calc of its own, so value, dependencies and result style are those of the argument.
 */
public final class UnorderContract {

    private UnorderContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Unorder")
            .signatures("<Set> Unorder(<Set>)")
            .returns(SET)
            .arity(1, 1)

            .resolvesTo(UnorderFunDef.class, SET)
            .resolvesWithCost(2, UnorderFunDef.class, MEMBER)   // Member -> Set
            .resolvesWithCost(2, UnorderFunDef.class, TUPLE)    // Tuple -> Set
            .resolvesWithCost(1, UnorderFunDef.class, LEVEL)    // Level -> Set
            .rejects(DIMENSION)   // Dimension does not convert to Set
            .rejects(HIERARCHY)   // Hierarchy does not convert to Set
            .rejects(NUMERIC)
            .rejects()             // arity 0
            .rejects(SET, SET)     // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("empty set",               "Unorder({})")
            .edgeCaseMdx("already-ordered set",      "Unorder([Geo].Members)")
            .edgeCaseMdx("member operand converts to a singleton set", "Unorder([Geo].[All Geo].[North])")

            // the order of the underlying set is preserved
            .value("Count(Unorder([Geo].Members))", "8")
            .value("SetToStr(Unorder([Geo].Members))", "{[Geo].[Geo].[All Geo], [Geo].[Geo].[North], "
                            + "[Geo].[Geo].[North].[A], [Geo].[Geo].[North].[B], "
                            + "[Geo].[Geo].[South], [Geo].[Geo].[South].[C], "
                            + "[Geo].[Geo].[South].[D], [Geo].[Geo].[South].[E]}")
            .value("Count(Unorder({}))", "0")

            .dependsOn("Unorder([Geo].Members)")

            .resultStyle("Unorder([Geo].Members)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Unorder([Geo].Members)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Unorder([Geo].Members)")

            .build();
}
