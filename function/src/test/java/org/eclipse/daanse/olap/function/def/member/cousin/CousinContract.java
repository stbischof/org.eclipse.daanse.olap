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
package org.eclipse.daanse.olap.function.def.member.cousin;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.SET;

/**
 * {@code Cousin(<Member>, <Ancestor Member>)} returns the member under the ancestor that has the
 * same relative position as the member has under its own parent, for example
 * {@code Cousin([Feb 2001], [Q3 2001])} is {@code [August 2001]}.
 *
 * <p>A null ancestor is returned as is. A member shallower than the ancestor gives the null
 * member of the hierarchy. An ancestor with too few descendants at the member's position also
 * gives the null member. Arguments from different hierarchies throw
 * {@code CousinHierarchyMismatchException} at evaluation, not at resolution.
 *
 * <p>The value cases cover the degenerate forms only: the cousin under the member's own parent
 * is the member itself. A cousin across parents, such as
 * {@code Cousin([Geo].[All Geo].[North].[A], [Geo].[All Geo].[South])}, which is {@code [C]}, is
 * not covered.
 */
public final class CousinContract {

    private CousinContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Cousin")
            .signatures("<Member> Cousin(<Member>, <Member>)")
            .returns(MEMBER)
            .arity(2, 2)

            .resolvesTo(CousinFunDef.class, MEMBER, MEMBER)
            .resolvesWithCost(1, CousinFunDef.class, HIERARCHY, MEMBER)   // Hierarchy -> Member
            .resolvesWithCost(1, CousinFunDef.class, MEMBER, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, CousinFunDef.class, DIMENSION, MEMBER)   // Dimension -> Member
            .rejects(SET, MEMBER)       // Set does not convert to Member
            .rejects(MEMBER, SET)
            .rejects(MEMBER, LEVEL)      // Level does not convert to Member
            .rejects()                   // arity 0
            .rejects(MEMBER)              // arity 1
            .rejects(MEMBER, MEMBER, MEMBER)   // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("self cousin (ancestor is own parent)", "Cousin([Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent)")
            .edgeCaseMdx("ancestor NULL",                 "Cousin([Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent.Parent)")
            .edgeCaseMdx("member shallower than ancestor", "Cousin([Geo].[All Geo].[North].Parent, [Geo].[All Geo].[North])")
            // resolves; the CousinHierarchyMismatchException is thrown only at evaluation
            .edgeCaseMdx("hierarchy mismatch (diagnosed exception at evaluation)",
                    "Cousin([Geo].[All Geo].[North], [Measures].[Amount])")

            .value("(Cousin([Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent) IS [Geo].[All Geo].[North])", "true")
            .value("(Cousin([Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent.Parent) IS [Geo].[All Geo].[North].Parent.Parent)", "true")
            .value("(Cousin([Geo].[All Geo].[North].Parent, [Geo].[All Geo].[North]) IS [Geo].[All Geo].[North].Parent.Parent)", "true")

            .dependsOn("Cousin([Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent)")

            .scalarResultStyle("(Cousin([Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent) IS [Geo].[All Geo].[North])")
            .build();
}
