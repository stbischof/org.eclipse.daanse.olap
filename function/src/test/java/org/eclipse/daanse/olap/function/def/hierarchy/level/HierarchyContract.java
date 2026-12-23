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
package org.eclipse.daanse.olap.function.def.hierarchy.level;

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
import org.eclipse.daanse.olap.function.def.hierarchy.member.MemberHierarchyFunDef;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * The contract of the MDX property {@code Hierarchy}: {@code <Level>.Hierarchy} and
 * {@code <Member>.Hierarchy} return the hierarchy the level or member belongs to.
 *
 * <p>The overloads take a Level or a Member. A Hierarchy argument reaches the Member overload (cost 1;
 * Hierarchy does not convert to Level). A Dimension argument converts to Member (cost 2) more cheaply
 * than to Level (cost 3). A Member argument resolves exactly, although the Level overload would accept
 * it at cost 1.
 */
public final class HierarchyContract {

    private HierarchyContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Hierarchy")
            .atom(PlainPropertyOperationAtom.class)
            .signatures(
                    "<Level>.Hierarchy",
                    "<Member>.Hierarchy")
            .returns(HIERARCHY)
            .arity(1, 1)

            .resolvesTo(LevelHierarchyFunDef.class, LEVEL)
            .resolvesTo(MemberHierarchyFunDef.class, MEMBER)
            .resolvesWithCost(1, MemberHierarchyFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, MemberHierarchyFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(SET)           // Set does not convert to anything
            .rejects(TUPLE)          // Tuple converts to Set/Numeric/String/Value only
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()               // arity 0
            .rejects(MEMBER, MEMBER)    // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("level reference",               "[Geo].[All Geo].[North].Level.Hierarchy")
            .edgeCaseMdx("member reference",               "[Geo].[All Geo].[North].Hierarchy")
            .edgeCaseMdx("hierarchy/dimension reference",  "[Geo].Hierarchy")

            .value("([Geo].[All Geo].[North].Hierarchy IS [Geo].Hierarchy)", "true")
            .value("([Geo].[All Geo].[North].Level.Hierarchy IS [Geo].Hierarchy)", "true")

            .dependsOn("[Geo].[All Geo].[North].Hierarchy")
            .dependsOn("[Geo].[All Geo].[North].Level.Hierarchy")

            .waive(Promise.RESULT_SHAPE,
                    "returns a Hierarchy, not a set; the Set ResultStyle promise does not apply")

            .build();
}
