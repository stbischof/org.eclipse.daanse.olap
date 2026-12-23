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
package org.eclipse.daanse.olap.function.def.set.ascendants;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code Ascendants(<Member>)}, which returns the member followed
 * by its ancestors up to the root. The null member gives the empty set.
 */
public final class AscendantsContract {

    private AscendantsContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Ascendants")
            .signatures("<Set> Ascendants(<Member>)")
            .returns(SET)
            .arity(1, 1)

            .resolvesTo(AscendantsFunDef.class, MEMBER)
            .resolvesWithCost(1, AscendantsFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, AscendantsFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(LEVEL)     // Level converts to Dimension/Hierarchy/Set, never Member
            .rejects(SET)
            .rejects(TUPLE)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects()                     // arity 0
            .rejects(MEMBER, MEMBER)       // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("inner member",          "Ascendants([Geo].[All Geo].[North])")
            .edgeCaseMdx("top-of-hierarchy member", "Ascendants([Geo].[All Geo].[North].Parent)")
            .edgeCaseMdx("null member",            "Ascendants([Geo].[All Geo].[North].Parent.Parent)")

            // the member itself comes first
            .value("Ascendants([Geo].[All Geo].[North]).Item(0).Name", "North")
            // [North].Parent.Parent is the null member
            .value("Count(Ascendants([Geo].[All Geo].[North].Parent.Parent))", "0")

            .dependsOn("Ascendants([Geo].[All Geo].[North])")
            .dependsOn("Ascendants([Geo].[All Geo].[North].Parent)")

            .resultStyle("Ascendants([Geo].[All Geo].[North])", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Ascendants([Geo].[All Geo].[North])", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Ascendants([Geo].[All Geo].[North])")
            .build();
}
