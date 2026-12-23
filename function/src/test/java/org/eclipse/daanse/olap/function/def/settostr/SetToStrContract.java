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
package org.eclipse.daanse.olap.function.def.settostr;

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
 * The contract of the MDX function {@code SetToStr(<Set>)}, which returns the set as a string:
 * {@code {m1, m2}} with unique names for a set of members, {@code {(a, b), (c, d)}} for a set of
 * tuples.
 */
public final class SetToStrContract {

    private SetToStrContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("SetToStr")
            .signatures("<String> SetToStr(<Set>)")
            .returns(STRING)
            .arity(1, 1)

            .resolvesTo(SetToStrFunDef.class, SET)
            .resolvesWithCost(2, SetToStrFunDef.class, MEMBER)   // Member -> Set
            .resolvesWithCost(2, SetToStrFunDef.class, TUPLE)    // Tuple -> Set
            .resolvesWithCost(1, SetToStrFunDef.class, LEVEL)    // Level -> Set
            .rejects(DIMENSION)   // Dimension converts to Member/Tuple/Hierarchy/Level, never Set
            .rejects(HIERARCHY)   // Hierarchy converts to Member/Dimension/Tuple, never Set
            .rejects(NUMERIC)
            .rejects()             // arity 0
            .rejects(SET, SET)     // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("empty set",              "SetToStr({})")
            .edgeCaseMdx("member set",              "SetToStr([Geo].Members)")
            .edgeCaseMdx("tuple set",                "SetToStr({([Geo].[All Geo].[North], [Measures].[Amount])})")
            .edgeCaseMdx("member argument, converted to a set", "SetToStr([Geo].[All Geo].[North])")

            .value("SetToStr({})", "{}")
            .value("SetToStr({[Geo].[All Geo].[North]})", "{[Geo].[Geo].[North]}")
            .value("SetToStr({([Geo].[All Geo].[North], [Measures].[Amount])})",
                   "{([Geo].[Geo].[North], [Measures].[Amount])}")

            .scalarDependsOn("SetToStr([Geo].Members)")

            .scalarResultStyle("SetToStr({})")

            .build();
}
