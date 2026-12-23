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
package org.eclipse.daanse.olap.function.def.level.member;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * The contract of the MDX property {@code Level}: {@code <Member>.Level} returns the level of a member.
 *
 * <p>There is one overload. Hierarchy and Dimension arguments convert to Member; a Level argument is
 * rejected because Level does not convert to Member.
 */
public final class LevelContract {

    private LevelContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Level")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Member>.Level")
            .returns(LEVEL)
            .arity(1, 1)

            .resolvesTo(MemberLevelFunDef.class, MEMBER)
            .resolvesWithCost(1, MemberLevelFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, MemberLevelFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(LEVEL)     // Level does not convert to Member
            .rejects(SET)
            .rejects(TUPLE)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                     // arity 0
            .rejects(MEMBER, MEMBER)       // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("region member",                  "[Geo].[All Geo].[North].Level")
            .edgeCaseMdx("root member (All)",                "[Geo].[All Geo].[North].Parent.Level")
            .edgeCaseMdx("null member",                      "[Geo].[All Geo].[North].Parent.Parent.Level")
            .edgeCaseMdx("hierarchy/dimension reference",    "[Geo].Level")

            // North and South sit on the same level
            .value("([Geo].[All Geo].[North].Level IS [Geo].[All Geo].[South].Level)", "true")

            .dependsOn("[Geo].[All Geo].[North].Level")

            .waive(Promise.RESULT_SHAPE,
                    "returns a Level, not a set; the Set ResultStyle promise does not apply")

            .build();
}
