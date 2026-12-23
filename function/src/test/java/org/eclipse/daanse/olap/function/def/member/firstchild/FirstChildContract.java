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
package org.eclipse.daanse.olap.function.def.member.firstchild;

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

/**
 * {@code <Member>.FirstChild} returns the first child of a member.
 *
 * <p>A member without children gives the null member of its hierarchy.
 */
public final class FirstChildContract {

    private FirstChildContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("FirstChild")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Member>.FirstChild")
            .returns(MEMBER)
            .arity(1, 1)

            .resolvesTo(FirstChildFunDef.class, MEMBER)
            .resolvesWithCost(1, FirstChildFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, FirstChildFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(LEVEL)     // Level does not convert to Member
            .rejects(SET)
            .rejects(TUPLE)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                     // arity 0
            .rejects(MEMBER, MEMBER)       // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("member with children (North)", "[Geo].[All Geo].[North].FirstChild")
            .edgeCaseMdx("All member",                   "[Geo].[All Geo].[North].Parent.FirstChild")
            .edgeCaseMdx("null member",                  "[Geo].[All Geo].[North].Parent.Parent.FirstChild")

            // North is not a leaf: its children are A and B, so North.FirstChild is A.
            // North.Parent.Parent is the null member of [Geo] (All has no parent), so the comparison
            // is false. The first child of All is North.
            .value("([Geo].[All Geo].[North].FirstChild IS [Geo].[All Geo].[North].Parent.Parent)", "false")
            .value("([Geo].[All Geo].[North].Parent.FirstChild IS [Geo].[All Geo].[North])", "true")
            // A is a leaf: no child, so the result is the null member of [Geo]
            .value("([Geo].[All Geo].[North].[A].FirstChild IS [Geo].[All Geo].Parent)", "true")


            .dependsOn("[Geo].[All Geo].[North].FirstChild")
            .dependsOn("[Geo].[All Geo].[North].Parent.FirstChild")

            .scalarResultStyle("([Geo].[All Geo].[North].FirstChild IS [Geo].[All Geo].[North].Parent.Parent)")

            .build();
}
