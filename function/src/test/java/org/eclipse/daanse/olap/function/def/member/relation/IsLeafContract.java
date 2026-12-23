/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.member.relation;

import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.LOGICAL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.testkit.function.FunctionContract;

/**
 * {@code IsLeaf(<Member>)} answers whether the member has no children, as Analysis Services answers it: a leaf and
 * a measure are leaves, a parent and the All member are not.
 */
public final class IsLeafContract {

    private IsLeafContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("IsLeaf")
            .atom(FunctionOperationAtom.class)
            .signatures("<Logical Expression> IsLeaf(<Member>)")
            .returns(LOGICAL)
            .arity(1, 1)

            .resolvesTo(MemberRelationFunDef.class, MEMBER)
            .resolvesWithCost(1, MemberRelationFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, MemberRelationFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(LEVEL)
            .rejects(SET)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                  // arity 0
            .rejects(MEMBER, MEMBER)    // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("leaf", "IsLeaf([Geo].[All Geo].[North].[A])")
            .edgeCaseMdx("parent", "IsLeaf([Geo].[All Geo].[North])")
            .edgeCaseMdx("All member", "IsLeaf([Geo].[All Geo])")

            .value("IsLeaf([Geo].[All Geo].[North].[A])", "true")
            .value("IsLeaf([Geo].[All Geo].[North])", "false")
            .value("IsLeaf([Geo].[All Geo])", "false")
            .value("IsLeaf([Measures].[Amount])", "true")

            .scalarDependsOn("IsLeaf([Geo].[All Geo].[North].[A])")   // depends on nothing
            .scalarResultStyle("IsLeaf([Geo].[All Geo].[North].[A])")

            .build();
}
