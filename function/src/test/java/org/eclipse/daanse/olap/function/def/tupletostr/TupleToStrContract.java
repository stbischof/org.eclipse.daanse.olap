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
package org.eclipse.daanse.olap.function.def.tupletostr;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

/**
 * The contract of the MDX function {@code TupleToStr(<Tuple>)}: the tuple as a string.
 *
 * <p>An argument that could be a member ({@code Member}, {@code Hierarchy} or {@code Dimension},
 * converted to a single-member tuple) is formatted as the bare unique name without parentheses.
 * A multi-member tuple is formatted as {@code "(a, b, ...)"}. {@code Level} does not convert to
 * {@code Tuple}. A null member gives the empty string, not MDX NULL; {@code valueIsNull} accepts
 * both, because both format as the empty string.
 */
public final class TupleToStrContract {

    private TupleToStrContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("TupleToStr")
            .signatures("<String> TupleToStr(<Tuple>)")
            .returns(STRING)
            .arity(1, 1)

            .resolvesTo(TupleToStrFunDef.class, TUPLE)
            .resolvesWithCost(1, TupleToStrFunDef.class, MEMBER)      // Member -> Tuple
            .resolvesWithCost(1, TupleToStrFunDef.class, HIERARCHY)   // Hierarchy -> Tuple
            .resolvesWithCost(2, TupleToStrFunDef.class, DIMENSION)   // Dimension -> Tuple
            .rejects(LEVEL)     // Level does not convert to Tuple
            .rejects(SET)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                  // arity 0
            .rejects(TUPLE, TUPLE)      // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("single member (member shortcut)",     "TupleToStr([Geo].[All Geo].[North])")
            .edgeCaseMdx("hierarchy reference (member shortcut)", "TupleToStr([Geo])")
            .edgeCaseMdx("genuine tuple",
                    "TupleToStr(([Geo].[All Geo].[North], [Measures].[Amount]))")
            .edgeCaseMdx("null member",                         "TupleToStr([Geo].[All Geo].[North].Parent.Parent)")

            .value("TupleToStr([Geo].[All Geo].[North])", "[Geo].[Geo].[North]")
            .value("TupleToStr(([Geo].[All Geo].[North], [Measures].[Amount]))",
                   "([Geo].[Geo].[North], [Measures].[Amount])")
            .valueIsNull("TupleToStr([Geo].[All Geo].[North].Parent.Parent)")

            .scalarDependsOn("TupleToStr([Geo].[All Geo].[North])")
            .scalarDependsOn("TupleToStr(([Geo].[All Geo].[North], [Measures].[Amount]))")

            .scalarResultStyle("TupleToStr([Geo].[All Geo].[North])")

            .build();
}
