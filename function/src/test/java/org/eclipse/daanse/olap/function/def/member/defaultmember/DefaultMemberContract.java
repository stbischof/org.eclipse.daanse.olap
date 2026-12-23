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
package org.eclipse.daanse.olap.function.def.member.defaultmember;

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
 * {@code <Hierarchy>.DefaultMember} returns the default member of a hierarchy.
 *
 * <p>Two resolvers share the atom. {@code DefaultMemberResolver} does all the dispatch: it
 * takes a {@code HIERARCHY}, and a Member, Level or Dimension converts to it.
 * {@code NonFunctionDefaultMemberResolver} never resolves; it only declares the second
 * signature {@code <Dimension>.DefaultMember} for the function metadata. Every type that
 * signature accepts also converts to {@code HIERARCHY}, so the two agree.
 */
public final class DefaultMemberContract {

    private DefaultMemberContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("DefaultMember")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Hierarchy>.DefaultMember", "<Dimension>.DefaultMember")
            .returns(MEMBER)
            .arity(1, 1)

            .resolvesTo(DefaultMemberFunDef.class, HIERARCHY)
            .resolvesWithCost(1, DefaultMemberFunDef.class, MEMBER)     // Member -> Hierarchy
            .resolvesWithCost(1, DefaultMemberFunDef.class, LEVEL)      // Level -> Hierarchy
            .resolvesWithCost(2, DefaultMemberFunDef.class, DIMENSION)  // Dimension -> Hierarchy
            .rejects(SET)      // Set does not convert to Hierarchy
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                       // arity 0
            .rejects(HIERARCHY, HIERARCHY)   // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("hierarchy/dimension reference", "[Geo].DefaultMember")
            .edgeCaseMdx("member reference",     "[Geo].[All Geo].[North].DefaultMember")
            .edgeCaseMdx("level reference",      "[Geo].[All Geo].[North].Level.DefaultMember")

            // [Geo] has an All member and no configured default, so its default member is All
            .value("([Geo].DefaultMember IS [Geo].[All Geo].[North].Parent)", "true")

            .dependsOn("[Geo].DefaultMember")
            .dependsOn("[Geo].[All Geo].[North].Level.DefaultMember")

            .scalarResultStyle("([Geo].DefaultMember IS [Geo].[All Geo].[North].Parent)")
            .build();
}
