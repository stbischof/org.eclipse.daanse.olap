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
package org.eclipse.daanse.olap.function.def.set.existing;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.mdx.model.api.expression.operation.PrefixOperationAtom;
import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX prefix operator {@code EXISTING <Set>}, which keeps the members of the
 * set that exist with the current member of every hierarchy in context. There is no function-call
 * syntax, and the declaration renders as {@code Existing <Set>} without a return category.
 *
 * <p>{@code ExistingCalc} reports a dependency only on the hierarchies of its Set argument, although
 * evaluation reads the current member of every hierarchy. The value cases run with default members
 * only, where nothing is filtered out; a slicer-restricted context is not covered.
 */
public final class ExistingContract {

    private ExistingContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Existing")
            .atom(PrefixOperationAtom.class)
            .signatures("Existing <Set>")
            .returns(SET)
            .arity(1, 1)

            .resolvesTo(ExistingFunDef.class, SET)
            .resolvesWithCost(2, ExistingFunDef.class, MEMBER)   // Member -> Set
            .resolvesWithCost(2, ExistingFunDef.class, TUPLE)    // Tuple -> Set
            .resolvesWithCost(1, ExistingFunDef.class, LEVEL)    // Level -> Set
            .rejects(DIMENSION)     // Dimension converts to Member/Tuple/Hierarchy/Level, never Set
            .rejects(HIERARCHY)     // Hierarchy converts to Member/Dimension/Tuple, never Set
            .rejects(NUMERIC)
            .rejects()               // arity 0
            .rejects(SET, SET)       // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("empty set",   "EXISTING {}")
            .edgeCaseMdx("full set",    "EXISTING [Geo].Members")
            .edgeCaseMdx("single member", "EXISTING {[Geo].[All Geo].[North]}")

            // every hierarchy is at its default member, so nothing is filtered out
            .value("Count(EXISTING [Geo].Members)", "8")
            .value("SetToStr(EXISTING [Geo].Members)", "{[Geo].[Geo].[All Geo], [Geo].[Geo].[North], "
                            + "[Geo].[Geo].[North].[A], [Geo].[Geo].[North].[B], "
                            + "[Geo].[Geo].[South], [Geo].[Geo].[South].[C], "
                            + "[Geo].[Geo].[South].[D], [Geo].[Geo].[South].[E]}")
            .value("Count(EXISTING {})", "0")

            .dependsOn("EXISTING [Geo].Members", "[Geo].[Geo]")

            .resultStyle("EXISTING [Geo].Members", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("EXISTING [Geo].Members", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("EXISTING [Geo].Members")

            .build();
}
