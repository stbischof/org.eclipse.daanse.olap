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
package org.eclipse.daanse.olap.function.def.numeric.ordinal;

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
 * {@code <Level>.Ordinal} returns the zero-based depth of a level.
 *
 * <p>It is a different property from {@code Level_Number}, which takes a member; {@code Ordinal}
 * takes the level itself.
 */
public final class OrdinalContract {

    private OrdinalContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Ordinal")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Level>.Ordinal")
            .returns(NUMERIC)
            .arity(1, 1)

            .resolvesTo(OrdinalFunDef.class, LEVEL)
            .resolvesWithCost(1, OrdinalFunDef.class, MEMBER)      // Member -> Level
            .resolvesWithCost(3, OrdinalFunDef.class, DIMENSION)   // Dimension -> Level
            .rejects(HIERARCHY)   // Hierarchy does not convert to Level at all
            .rejects(SET)
            .rejects(TUPLE)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                   // arity 0
            .rejects(LEVEL, LEVEL)       // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("middle level (Region)",         "[Geo].[All Geo].[North].Level.Ordinal")
            .edgeCaseMdx("root level (All)",               "[Geo].[All Geo].[North].Parent.Level.Ordinal")
            .edgeCaseMdx("member reference",               "[Geo].[All Geo].[North].Ordinal")
            .edgeCaseMdx("dimension reference",            "[Geo].Dimension.Ordinal")

            // the All level has depth 0, the level of North below it depth 1
            .value("[Geo].[All Geo].[North].Level.Ordinal", "1")
            .value("[Geo].[All Geo].[North].Parent.Level.Ordinal", "0")
            // Dimension -> Level goes through the current member of the default hierarchy,
            // the All member here, whose level sits at depth 0
            .value("[Geo].Dimension.Ordinal", "0")

            .scalarDependsOn("[Geo].[All Geo].[North].Level.Ordinal")

            .scalarResultStyle("[Geo].[All Geo].[North].Level.Ordinal")

            .build();
}
