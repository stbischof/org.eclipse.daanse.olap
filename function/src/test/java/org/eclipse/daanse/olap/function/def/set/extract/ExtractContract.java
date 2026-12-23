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
package org.eclipse.daanse.olap.function.def.set.extract;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code Extract(<Set>, <Hierarchy>[, <Hierarchy>...])}, which
 * returns the distinct tuples of the set reduced to the named hierarchies: the opposite of
 * Crossjoin.
 *
 * <p>The hand-written resolver checks only that the arguments convert to Set and Hierarchy. That
 * each hierarchy belongs to the set and is named once is checked when the call is typed and
 * compiled, and raises a diagnosed {@code OlapRuntimeException}; the last two edge cases cover it.
 */
public final class ExtractContract {

    private ExtractContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Extract")
            .signatures("<Set> Extract(<Set>, <Hierarchy>)")
            .returns(SET)
            .arity(2, Integer.MAX_VALUE)

            .resolvesTo(ExtractFunDef.class, SET, HIERARCHY)
            .resolvesTo(ExtractFunDef.class, SET, HIERARCHY, HIERARCHY)
            .resolvesWithCost(1, ExtractFunDef.class, SET, LEVEL)      // Level -> Hierarchy
            .resolvesWithCost(2, ExtractFunDef.class, SET, DIMENSION)  // Dimension -> Hierarchy
            .resolvesWithCost(1, ExtractFunDef.class, SET, MEMBER)     // Member -> Hierarchy
            .resolvesWithCost(2, ExtractFunDef.class, MEMBER, HIERARCHY)   // Member -> Set
            .resolvesWithCost(1, ExtractFunDef.class, LEVEL, HIERARCHY)    // Level -> Set
            .rejects(SET)              // arity 1, a Hierarchy is required
            .rejects()                 // arity 0
            .rejects(SET, STRING)      // String does not convert to Hierarchy
            .rejects(SET, NUMERIC)     // Numeric does not convert to Hierarchy

            .autoEdgeCases()
            .edgeCaseMdx("single hierarchy (degenerates to Distinct)",
                         "Extract([Geo].Members, [Geo])")
            .edgeCaseMdx("extract one hierarchy from a crossjoin",
                         "Extract(Crossjoin([Geo].Members, {[Measures].[Amount]}), [Measures])")
            .edgeCaseMdx("extract every hierarchy of a crossjoin",
                         "Extract(Crossjoin([Geo].Members, {[Measures].[Amount]}), [Geo], [Measures])")
            .edgeCaseMdx("empty set", "Extract({}, [Geo])")
            .edgeCaseMdx("hierarchy not one of the set's own",
                         "Extract([Geo].Members, [Measures])")
            .edgeCaseMdx("hierarchy extracted twice",
                         "Extract(Crossjoin([Geo].Members, {[Measures].[Amount]}), [Geo], [Geo])")

            // the only hierarchy of the set: duplicate elimination, and [Geo].Members is distinct
            .value("Count(Extract([Geo].Members, [Geo]))", "8")
            .value("SetToStr(Extract([Geo].Members, [Geo]))", "{[Geo].[Geo].[All Geo], [Geo].[Geo].[North], "
                            + "[Geo].[Geo].[North].[A], [Geo].[Geo].[North].[B], "
                            + "[Geo].[Geo].[South], [Geo].[Geo].[South].[C], "
                            + "[Geo].[Geo].[South].[D], [Geo].[Geo].[South].[E]}")
            // the [Geo] x [Measures] tuples collapse to the one Measures member
            .value("Count(Extract(Crossjoin([Geo].Members, {[Measures].[Amount]}), [Measures]))", "1")
            .value("Count(Extract(Crossjoin([Geo].Members, {[Measures].[Amount]}), [Geo]))", "8")

            .dependsOn("Extract([Geo].Members, [Geo])")
            // [Geo].Members and a set of literal members are constant: no dependency
            .dependsOn("Extract(Crossjoin([Geo].Members, {[Measures].[Amount]}), [Geo])")

            .resultStyle("Extract(Crossjoin([Geo].Members, {[Measures].[Amount]}), [Geo])",
                         ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Extract(Crossjoin([Geo].Members, {[Measures].[Amount]}), [Geo])",
                         ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Extract(Crossjoin([Geo].Members, {[Measures].[Amount]}), [Geo])")

            .build();
}
