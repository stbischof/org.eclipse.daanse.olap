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
package org.eclipse.daanse.olap.function.def.member.firstsibling;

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
 * {@code <Member>.FirstSibling} returns the first child of the member's parent.
 *
 * <p>A root member takes the first root member of its hierarchy. The null member returns
 * itself. The member is always among the siblings it looks up, so the list is never empty.
 */
public final class FirstSiblingContract {

    private FirstSiblingContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("FirstSibling")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Member>.FirstSibling")
            .returns(MEMBER)
            .arity(1, 1)

            .resolvesTo(FirstSiblingFunDef.class, MEMBER)
            .resolvesWithCost(1, FirstSiblingFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, FirstSiblingFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(LEVEL)     // Level does not convert to Member
            .rejects(SET)
            .rejects(TUPLE)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                     // arity 0
            .rejects(MEMBER, MEMBER)       // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("member with siblings",       "[Geo].[All Geo].[South].FirstSibling")
            .edgeCaseMdx("root member (All)",          "[Geo].[All Geo].[North].Parent.FirstSibling")
            .edgeCaseMdx("null member",                "[Geo].[All Geo].[North].Parent.Parent.FirstSibling")

            // the children of All are North (index 0) and South (index 1)
            .value("([Geo].[All Geo].[South].FirstSibling IS [Geo].[All Geo].[North])", "true")
            .value("([Geo].[All Geo].[North].FirstSibling IS [Geo].[All Geo].[North])", "true")
            .value("([Geo].[All Geo].[North].Parent.FirstSibling IS [Geo].[All Geo].[North].Parent)", "true")
            .value("([Geo].[All Geo].[North].Parent.Parent.FirstSibling IS [Geo].[All Geo].[North].Parent.Parent)", "true")

            .dependsOn("[Geo].[All Geo].[South].FirstSibling")
            .dependsOn("[Geo].[All Geo].[North].Parent.FirstSibling")

            .scalarResultStyle("([Geo].[All Geo].[South].FirstSibling IS [Geo].[All Geo].[North])")

            .build();
}
