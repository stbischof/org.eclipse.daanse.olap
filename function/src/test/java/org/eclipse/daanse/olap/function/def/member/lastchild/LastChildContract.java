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
package org.eclipse.daanse.olap.function.def.member.lastchild;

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
 * {@code <Member>.LastChild} returns the last child of a member.
 *
 * <p>A member without children gives the null member of its hierarchy.
 */
public final class LastChildContract {

    private LastChildContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("LastChild")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Member>.LastChild")
            .returns(MEMBER)
            .arity(1, 1)

            .resolvesTo(LastChildFunDef.class, MEMBER)
            .resolvesWithCost(1, LastChildFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, LastChildFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(LEVEL)     // Level does not convert to Member
            .rejects(SET)
            .rejects(TUPLE)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                     // arity 0
            .rejects(MEMBER, MEMBER)       // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("member with children (North)", "[Geo].[All Geo].[North].LastChild")
            .edgeCaseMdx("All member",                   "[Geo].[All Geo].[North].Parent.LastChild")
            .edgeCaseMdx("null member",                  "[Geo].[All Geo].[North].Parent.Parent.LastChild")

            // North is not a leaf: its children are A and B, so North.LastChild is B.
            // North.Parent.Parent is the null member of [Geo] (All has no parent), so the comparison
            // is false. The last child of All is South.
            .value("([Geo].[All Geo].[North].LastChild IS [Geo].[All Geo].[North].Parent.Parent)", "false")
            .value("([Geo].[All Geo].[North].Parent.LastChild IS [Geo].[All Geo].[South])", "true")
            // A is a leaf: no child, so the result is the null member of [Geo]
            .value("([Geo].[All Geo].[North].[A].LastChild IS [Geo].[All Geo].Parent)", "true")


            .dependsOn("[Geo].[All Geo].[North].LastChild")
            .dependsOn("[Geo].[All Geo].[North].Parent.LastChild")

            .scalarResultStyle("([Geo].[All Geo].[North].LastChild IS [Geo].[All Geo].[North].Parent.Parent)")

            .build();
}
