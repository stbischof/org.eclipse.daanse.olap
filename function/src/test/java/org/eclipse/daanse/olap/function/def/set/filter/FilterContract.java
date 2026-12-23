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
package org.eclipse.daanse.olap.function.def.set.filter;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.LOGICAL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code Filter(<Set>, <Logical Expression>)}, which returns the
 * tuples of the set for which the condition is true.
 *
 * <p>{@code FilterFunDef} compiles to an iterable or a list form, depending on the result styles
 * the caller accepts and on what the Set argument returns. A hierarchy of the Set argument is
 * never reported as a dependency, even when the condition reads its {@code CurrentMember}: the
 * iteration sets that member. Other dependencies of the condition are reported.
 */
public final class FilterContract {

    private FilterContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Filter")
            .signatures("<Set> Filter(<Set>, <Logical Expression>)")
            .returns(SET)
            .arity(2, 2)

            .resolvesTo(FilterFunDef.class, SET, LOGICAL)
            .resolvesWithCost(2, FilterFunDef.class, MEMBER, LOGICAL)   // Member -> Set
            .resolvesWithCost(1, FilterFunDef.class, LEVEL, LOGICAL)    // Level -> Set
            .resolvesWithCost(2, FilterFunDef.class, SET, NUMERIC)      // Numeric -> Logical
            .rejects(SET)               // arity 1
            .rejects()                  // arity 0
            .rejects(SET, STRING)       // String does not convert to Logical
            .rejects(SET, SET)          // Set does not convert to Logical
            .rejects(SET, LOGICAL, LOGICAL)   // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("empty set",               "Filter({}, 1 = 1)")
            .edgeCaseMdx("condition always true",    "Filter([Geo].Members, 1 = 1)")
            .edgeCaseMdx("condition always false",   "Filter([Geo].Members, 1 = 0)")
            .edgeCaseMdx("condition on CurrentMember", "Filter([Geo].Members, [Geo].CurrentMember IS [Geo].[All Geo].[North])")
            .edgeCaseMdx("named-set alias forces iterable", "Filter([Geo].Members AS t, 1 = 1)")

            .value("Count(Filter([Geo].Members, 1 = 1))", "8")
            .value("Count(Filter([Geo].Members, 1 = 0))", "0")
            .value("SetToStr(Filter([Geo].Members, [Geo].CurrentMember IS [Geo].[All Geo].[North]))", "{[Geo].[Geo].[North]}")
            .value("Count(Filter({}, 1 = 1))", "0")

            // [Geo] is the set's hierarchy; a fixed member depends on every hierarchy except its own
            .doesNotDependOn("Filter([Geo].Members, [Measures].[Amount] > 1000)",
                    "[Geo].[Geo]", "[Measures]")
            // the iteration sets [Geo].CurrentMember, so the call depends on nothing
            .dependsOn("Filter([Geo].Members, [Geo].CurrentMember IS [Geo].[All Geo].[North])")

            .resultStyle("Filter([Geo].Members, 1 = 1)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Filter([Geo].Members, 1 = 1)", ResultStyle.ITERABLE, ResultStyle.ITERABLE)
            .independentMutableList("Filter([Geo].Members, 1 = 1)")

            .build();
}
