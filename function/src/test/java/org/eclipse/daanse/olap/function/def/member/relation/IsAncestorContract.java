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

import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.LOGICAL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.testkit.function.FunctionContract;

/**
 * {@code IsAncestor(<Member>, <Member>)} answers whether the first member stands above the second in their hierarchy,
 * as Analysis Services answers it: strictly, a member is not its own
 * ancestor.
 */
public final class IsAncestorContract {

    private IsAncestorContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("IsAncestor")
            .atom(FunctionOperationAtom.class)
            .signatures("<Logical Expression> IsAncestor(<Member>, <Member>)")
            .returns(LOGICAL)
            .arity(2, 2)

            .resolvesTo(MemberRelationFunDef.class, MEMBER, MEMBER)
            .rejects(LEVEL, MEMBER)
            .rejects(SET, MEMBER)
            .rejects(NUMERIC, MEMBER)
            .rejects(STRING, MEMBER)
            .rejects(MEMBER)            // arity 1
            .rejects(MEMBER, MEMBER, MEMBER)   // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("All above a leaf", "IsAncestor([Geo].[All Geo], [Geo].[All Geo].[North].[A])")
            .edgeCaseMdx("the member itself", "IsAncestor([Geo].[All Geo].[North].[A], [Geo].[All Geo].[North].[A])")
            .edgeCaseMdx("the wrong way round", "IsAncestor([Geo].[All Geo].[North].[A], [Geo].[All Geo].[North])")

            .value("IsAncestor([Geo].[All Geo], [Geo].[All Geo].[North].[A])", "true")
            .value("IsAncestor([Geo].[All Geo].[North], [Geo].[All Geo].[North].[A])", "true")
            .value("IsAncestor([Geo].[All Geo].[North].[A], [Geo].[All Geo].[North].[A])", "false")
            .value("IsAncestor([Geo].[All Geo].[North].[A], [Geo].[All Geo].[North])", "false")
            .value("IsAncestor([Geo].[All Geo], [Geo].[All Geo])", "false")

            .scalarDependsOn("IsAncestor([Geo].[All Geo].[North], [Geo].[All Geo].[North].[A])")   // depends on nothing
            .scalarResultStyle("IsAncestor([Geo].[All Geo].[North], [Geo].[All Geo].[North].[A])")

            .build();
}
