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
package org.eclipse.daanse.olap.function.def.hierarchy.member;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;

/**
 * The contract of the MDX property {@code CurrentMember}: {@code <Hierarchy>.CurrentMember} returns
 * the member of the hierarchy in the current evaluation context.
 *
 * <p>Without an override in scope the current member is the hierarchy's default, here the All member.
 * The result depends on exactly the hierarchy it reads.
 */
public final class CurrentMemberContract {

    private CurrentMemberContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("CurrentMember")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Hierarchy>.CurrentMember")
            .returns(MEMBER)
            .arity(1, 1)

            .resolvesTo(HierarchyCurrentMemberFunDef.class, HIERARCHY)
            .resolvesWithCost(1, HierarchyCurrentMemberFunDef.class, MEMBER)   // Member -> Hierarchy
            .resolvesWithCost(1, HierarchyCurrentMemberFunDef.class, LEVEL)    // Level -> Hierarchy
            .resolvesWithCost(2, HierarchyCurrentMemberFunDef.class, DIMENSION) // Dimension -> Hierarchy
            .rejects(SET)      // Set never converts to Hierarchy
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                       // arity 0
            .rejects(HIERARCHY, HIERARCHY)   // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("hierarchy reference",  "[Geo].CurrentMember")
            .edgeCaseMdx("member reference",     "[Geo].[All Geo].[North].CurrentMember")
            .edgeCaseMdx("level reference",      "[Geo].[All Geo].[North].Level.CurrentMember")

            // no override in scope: the current member is the All member
            .value("([Geo].CurrentMember IS [Geo].[All Geo].[North].Parent)", "true")

            // depends on its own hierarchy and nothing else
            .dependsOn("[Geo].CurrentMember", "[Geo].[Geo]")
            .dependsOn("[Geo].[All Geo].[North].Level.CurrentMember", "[Geo].[Geo]")

            .scalarResultStyle("([Geo].CurrentMember IS [Geo].[All Geo].[North].Parent)")
            .build();
}
