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
package org.eclipse.daanse.olap.function.def.set.children;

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
import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX property {@code <Member>.Children}, which returns the children of a
 * member. A leaf and the null member give the empty set. The result list is immutable.
 */
public final class ChildrenContract {

    private ChildrenContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Children")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Member>.Children")
            .returns(SET)
            .arity(1, 1)

            .resolvesTo(ChildrenFunDef.class, MEMBER)
            .resolvesWithCost(1, ChildrenFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, ChildrenFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(LEVEL)     // Level converts to Dimension/Hierarchy/Set, never Member
            .rejects(SET)
            .rejects(TUPLE)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                     // arity 0
            .rejects(MEMBER, MEMBER)       // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("inner member",            "[Geo].[All Geo].[North].Children")
            .edgeCaseMdx("member with children",     "[Geo].[All Geo].[North].Parent.Children")
            .edgeCaseMdx("null member",              "[Geo].[All Geo].[North].Parent.Parent.Children")

            // [North] has the children A and B; the All member has North and South
            .value("Count([Geo].[All Geo].[North].Children)",           "2")
            .value("SetToStr([Geo].[All Geo].[North].Parent.Children)", "{[Geo].[Geo].[North], [Geo].[Geo].[South]}")
            // a leaf has no children
            .value("Count([Geo].[All Geo].[North].[A].Children)", "0")


            .dependsOn("[Geo].[All Geo].[North].Children")
            .dependsOn("[Geo].[All Geo].[North].Parent.Children")

            // ChildrenCalc returns an immutable list: LIST, and no independentMutableList case
            .resultStyle("[Geo].[All Geo].[North].Children", ResultStyle.LIST, ResultStyle.LIST)
            .resultStyle("[Geo].[All Geo].[North].Children", ResultStyle.ITERABLE, ResultStyle.LIST)
            .build();
}
