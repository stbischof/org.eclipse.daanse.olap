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
package org.eclipse.daanse.olap.function.def.nativizeset;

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
 * {@code NativizeSet(<Set>)} is an optimization hint: it asks the engine to evaluate its argument
 * through a native SQL rewrite and returns the same tuples as the argument alone.
 *
 * <p>For a single-hierarchy set the compiled calc wraps the argument's own calc in a
 * transparent delegate, so {@code NativizeSet([Geo].Members)} evaluates like
 * {@code [Geo].Members}.
 */
public final class NativizeSetContract {

    private NativizeSetContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("NativizeSet")
            .signatures("<Set> NativizeSet(<Set>)")
            .returns(SET)
            .arity(1, 1)

            .resolvesTo(NativizeSetFunDef.class, SET)
            .resolvesWithCost(2, NativizeSetFunDef.class, MEMBER)   // Member -> Set
            .resolvesWithCost(2, NativizeSetFunDef.class, TUPLE)    // Tuple -> Set
            .resolvesWithCost(1, NativizeSetFunDef.class, LEVEL)    // Level -> Set
            .rejects(DIMENSION)   // Dimension does not convert to Set
            .rejects(HIERARCHY)   // Hierarchy does not convert to Set
            .rejects(NUMERIC)
            .rejects()             // arity 0
            .rejects(SET, SET)     // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("empty set",              "NativizeSet({})")
            .edgeCaseMdx("simple set",              "NativizeSet([Geo].Members)")
            .edgeCaseMdx("member operand",           "NativizeSet([Geo].[All Geo].[North])")
            .edgeCaseMdx("crossjoined set",          "NativizeSet([Geo].Members * [Measures].[Amount])")

            .value("Count(NativizeSet([Geo].Members))", "8")
            .value("SetToStr(NativizeSet({[Geo].[All Geo].[North]}))", "{[Geo].[Geo].[North]}")

            .dependsOn("NativizeSet([Geo].Members)")

            .resultStyle("NativizeSet([Geo].Members)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("NativizeSet([Geo].Members)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("NativizeSet([Geo].Members)")

            .build();
}
