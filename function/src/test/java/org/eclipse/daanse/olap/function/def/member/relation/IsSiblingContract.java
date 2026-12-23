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
 * {@code IsSibling(<Member>, <Member>)} answers whether the two members share their parent, as Analysis Services
 * answers it: a member is its own sibling, the All member the All
 * member's, a parent is no sibling of its child.
 */
public final class IsSiblingContract {

    private IsSiblingContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("IsSibling")
            .atom(FunctionOperationAtom.class)
            .signatures("<Logical Expression> IsSibling(<Member>, <Member>)")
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
            .edgeCaseMdx("two regions", "IsSibling([Geo].[All Geo].[North], [Geo].[All Geo].[South])")
            .edgeCaseMdx("the member itself", "IsSibling([Geo].[All Geo].[North].[A], [Geo].[All Geo].[North].[A])")
            .edgeCaseMdx("a parent and its child", "IsSibling([Geo].[All Geo].[North], [Geo].[All Geo].[North].[A])")

            .value("IsSibling([Geo].[All Geo].[North], [Geo].[All Geo].[South])", "true")
            .value("IsSibling([Geo].[All Geo].[North].[A], [Geo].[All Geo].[North].[B])", "true")
            .value("IsSibling([Geo].[All Geo].[North].[A], [Geo].[All Geo].[North].[A])", "true")
            .value("IsSibling([Geo].[All Geo].[North], [Geo].[All Geo].[North].[A])", "false")
            .value("IsSibling([Geo].[All Geo].[North].[A], [Geo].[All Geo].[South].[C])", "false")
            .value("IsSibling([Geo].[All Geo], [Geo].[All Geo])", "true")

            .scalarDependsOn("IsSibling([Geo].[All Geo].[North], [Geo].[All Geo].[South])")   // depends on nothing
            .scalarResultStyle("IsSibling([Geo].[All Geo].[North], [Geo].[All Geo].[South])")

            .build();
}
