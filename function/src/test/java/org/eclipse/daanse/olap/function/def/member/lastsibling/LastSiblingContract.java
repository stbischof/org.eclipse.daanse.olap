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
package org.eclipse.daanse.olap.function.def.member.lastsibling;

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
 * {@code <Member>.LastSibling} returns the last child of the member's parent.
 *
 * <p>A root member takes the last root member of its hierarchy. The null member returns
 * itself. The member is always among the siblings it looks up, so the list is never empty.
 */
public final class LastSiblingContract {

    private LastSiblingContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("LastSibling")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Member>.LastSibling")
            .returns(MEMBER)
            .arity(1, 1)

            .resolvesTo(LastSiblingFunDef.class, MEMBER)
            .resolvesWithCost(1, LastSiblingFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, LastSiblingFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(LEVEL)     // Level does not convert to Member
            .rejects(SET)
            .rejects(TUPLE)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                     // arity 0
            .rejects(MEMBER, MEMBER)       // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("member with siblings",       "[Geo].[All Geo].[North].LastSibling")
            .edgeCaseMdx("root member (All)",          "[Geo].[All Geo].[North].Parent.LastSibling")
            .edgeCaseMdx("null member",                "[Geo].[All Geo].[North].Parent.Parent.LastSibling")

            // the children of All are North (index 0) and South (index 1)
            .value("([Geo].[All Geo].[North].LastSibling IS [Geo].[All Geo].[South])", "true")
            .value("([Geo].[All Geo].[South].LastSibling IS [Geo].[All Geo].[South])", "true")
            .value("([Geo].[All Geo].[North].Parent.LastSibling IS [Geo].[All Geo].[North].Parent)", "true")
            .value("([Geo].[All Geo].[North].Parent.Parent.LastSibling IS [Geo].[All Geo].[North].Parent.Parent)", "true")

            .dependsOn("[Geo].[All Geo].[North].LastSibling")
            .dependsOn("[Geo].[All Geo].[North].Parent.LastSibling")

            .scalarResultStyle("([Geo].[All Geo].[North].LastSibling IS [Geo].[All Geo].[South])")

            .build();
}
