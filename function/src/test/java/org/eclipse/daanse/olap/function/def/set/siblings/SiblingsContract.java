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
package org.eclipse.daanse.olap.function.def.set.siblings;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;

import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX property {@code <Member>.Siblings}, which returns the children of the
 * member's parent, including the member itself. A root member gets the root members of its
 * hierarchy. The null member has no siblings, not even itself.
 */
public final class SiblingsContract {

    private SiblingsContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Siblings")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Member>.Siblings")
            .returns(SET)
            .arity(1, 1)

            .resolvesTo(SiblingsFunDef.class, MEMBER)
            .resolvesWithCost(1, SiblingsFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, SiblingsFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(SET)          // Set does not convert to Member
            .rejects(LEVEL)         // Level converts to Dimension/Hierarchy/Set, never Member
            .rejects(NUMERIC)
            .rejects(MEMBER, MEMBER)   // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("ordinary member",  "[Geo].[All Geo].[North].Siblings")
            .edgeCaseMdx("root member (All)", "[Geo].[All Geo].[North].Parent.Siblings")
            .edgeCaseMdx("null member",       "[Geo].[All Geo].[North].Parent.Parent.Siblings")

            // North and South are the children of the All member
            .value("Count([Geo].[All Geo].[North].Siblings)", "2")
            // the All member is the only root member
            .value("Count([Geo].[All Geo].[North].Parent.Siblings)", "1")
            // [North].Parent.Parent is the null member
            .value("Count([Geo].[All Geo].[North].Parent.Parent.Siblings)", "0")

            .dependsOn("[Geo].[All Geo].[North].Siblings")

            .resultStyle("[Geo].[All Geo].[North].Siblings", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("[Geo].[All Geo].[North].Siblings", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("[Geo].[All Geo].[North].Siblings")

            .build();
}
