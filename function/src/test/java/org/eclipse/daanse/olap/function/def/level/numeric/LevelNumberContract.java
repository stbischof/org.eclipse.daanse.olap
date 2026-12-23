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
package org.eclipse.daanse.olap.function.def.level.numeric;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;

/**
 * The contract of the MDX property {@code Level_Number}: {@code <Member>.Level_Number} returns the
 * zero-based depth of the member's level.
 *
 * <p>It is a separate property from {@code Level} and accepts the same arguments: Hierarchy and
 * Dimension convert to Member, Level does not.
 */
public final class LevelNumberContract {

    private LevelNumberContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Level_Number")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Member>.Level_Number")
            .returns(INTEGER)
            .arity(1, 1)

            .resolvesTo(LevelNumberFunDef.class, MEMBER)
            .resolvesWithCost(1, LevelNumberFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, LevelNumberFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(LEVEL)     // Level does not convert to Member
            .rejects(SET)
            .rejects(TUPLE)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                     // arity 0
            .rejects(MEMBER, MEMBER)       // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("region member",               "[Geo].[All Geo].[North].Level_Number")
            .edgeCaseMdx("root member (All)",             "[Geo].[All Geo].[North].Parent.Level_Number")
            .edgeCaseMdx("null member",                   "[Geo].[All Geo].[North].Parent.Parent.Level_Number")
            .edgeCaseMdx("hierarchy/dimension reference", "[Geo].Level_Number")

            // the All member is at depth 0, its children at depth 1
            .value("[Geo].[All Geo].[North].Level_Number", "1")
            .value("[Geo].[All Geo].[South].Level_Number", "1")
            .value("[Geo].[All Geo].[North].Parent.Level_Number", "0")

            .scalarDependsOn("[Geo].[All Geo].[North].Level_Number")

            .scalarResultStyle("[Geo].[All Geo].[North].Level_Number")

            .build();
}
