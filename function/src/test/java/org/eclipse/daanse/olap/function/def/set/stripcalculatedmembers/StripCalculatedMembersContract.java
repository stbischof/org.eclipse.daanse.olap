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
package org.eclipse.daanse.olap.function.def.set.stripcalculatedmembers;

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
 * The contract of the MDX function {@code StripCalculatedMembers(<Set>)}, which removes the
 * calculated members from a set. {@code [Geo]} has none, so the value cases show a set of stored
 * members passing through unchanged.
 */
public final class StripCalculatedMembersContract {

    private StripCalculatedMembersContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("StripCalculatedMembers")
            .signatures("<Set> StripCalculatedMembers(<Set>)")
            .returns(SET)
            .arity(1, 1)

            .resolvesTo(StripCalculatedMembersFunDef.class, SET)
            .resolvesWithCost(2, StripCalculatedMembersFunDef.class, MEMBER)   // Member -> Set
            .resolvesWithCost(2, StripCalculatedMembersFunDef.class, TUPLE)    // Tuple -> Set
            .resolvesWithCost(1, StripCalculatedMembersFunDef.class, LEVEL)    // Level -> Set
            .rejects(DIMENSION)   // Dimension converts to Member/Tuple/Hierarchy/Level, never Set
            .rejects(HIERARCHY)   // Hierarchy converts to Member/Dimension/Tuple, never Set
            .rejects(NUMERIC)
            .rejects()             // arity 0
            .rejects(SET, SET)     // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("empty set",              "StripCalculatedMembers({})")
            .edgeCaseMdx("no calculated members",  "StripCalculatedMembers([Geo].Members)")
            .edgeCaseMdx("member argument, converted to a set", "StripCalculatedMembers([Geo].[All Geo].[North])")

            .value("Count(StripCalculatedMembers([Geo].Members))", "8")
            .value("Count(StripCalculatedMembers({}))", "0")

            .dependsOn("StripCalculatedMembers([Geo].Members)")

            .resultStyle("StripCalculatedMembers([Geo].Members)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("StripCalculatedMembers([Geo].Members)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("StripCalculatedMembers([Geo].Members)")

            .build();
}
