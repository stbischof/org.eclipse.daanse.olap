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
package org.eclipse.daanse.olap.function.def.nonempty;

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
 * {@code NonEmpty(<Set1>[, <Set2>])} returns the tuples of {@code Set1} that are non-empty.
 *
 * <p>With {@code Set2}, a tuple of {@code Set1} survives if it is non-empty in combination with
 * any tuple of {@code Set2}. This is an existential test, not a cross join: the result keeps the
 * arity of {@code Set1}. An empty {@code Set2} is treated like no {@code Set2}.
 */
public final class NonEmptyContract {

    private NonEmptyContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("NonEmpty")
            .signatures("<Set> NonEmpty(<Set>, <Set>)")
            .returns(SET)
            .arity(1, 2)

            .resolvesTo(NonEmptyFunDef.class, SET)
            .resolvesTo(NonEmptyFunDef.class, SET, SET)
            .resolvesWithCost(2, NonEmptyFunDef.class, MEMBER)   // Member -> Set
            .resolvesWithCost(2, NonEmptyFunDef.class, TUPLE)    // Tuple -> Set
            .resolvesWithCost(1, NonEmptyFunDef.class, LEVEL)    // Level -> Set
            .rejects(DIMENSION)   // Dimension does not convert to Set
            .rejects(HIERARCHY)   // Hierarchy does not convert to Set
            .rejects(NUMERIC)
            .rejects()                 // arity 0
            .rejects(SET, SET, SET)    // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("empty first set",        "NonEmpty({}, [Geo].Members)")
            .edgeCaseMdx("empty second set",       "NonEmpty([Geo].Members, {})")
            .edgeCaseMdx("both sets empty",        "NonEmpty({}, {})")
            .edgeCaseMdx("single-set form",        "NonEmpty([Geo].Members)")
            .edgeCaseMdx("member operand",         "NonEmpty([Geo].[All Geo].[North])")

            .value("Count(NonEmpty([Geo].Members, {[Measures].[Amount]}))", "8")
            .value("Count(NonEmpty({}, [Geo].Members))", "0")
            // an empty Set2 counts as absent: Set1 is tested in the current context,
            // where every Geo member has an [Amount]
            .value("Count(NonEmpty([Geo].Members, {}))", "8")

            // the emptiness check reads the cell in the caller's context: every hierarchy the sets do not set
            .dependsOn("NonEmpty([Geo].Members, {[Measures].[Amount]})", "[Sparse].[Sparse]", "[Time].[Time]")

            .resultStyle("NonEmpty([Geo].Members, {[Measures].[Amount]})",
                         ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("NonEmpty([Geo].Members, {[Measures].[Amount]})",
                         ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("NonEmpty([Geo].Members, {[Measures].[Amount]})")

            .build();
}
