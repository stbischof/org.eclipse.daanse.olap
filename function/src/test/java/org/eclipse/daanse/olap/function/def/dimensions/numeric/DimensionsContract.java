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
package org.eclipse.daanse.olap.function.def.dimensions.numeric;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.function.def.dimensions.string.DimensionsStringFunDef;

/**
 * {@code Dimensions(<Numeric Expression>)} and {@code Dimensions(<String>)} return a hierarchy by
 * ordinal or by name. Despite the name both return {@code HIERARCHY}, as Analysis Services does.
 *
 * <p>{@code MEMBER} and {@code TUPLE} convert to {@code NUMERIC} (cost 3) more cheaply than to
 * {@code STRING} (cost 4), so they resolve to the numeric overload. The argument is a scalar, so
 * the call depends on no hierarchy.
 */
public final class DimensionsContract {

    private DimensionsContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Dimensions")
            .atom(FunctionOperationAtom.class)
            .signatures(
                    "<Hierarchy> Dimensions(<Numeric Expression>)",
                    "<Hierarchy> Dimensions(<String>)")
            .returns(HIERARCHY)
            .arity(1, 1)

            .resolvesTo(DimensionsNumericFunDef.class, NUMERIC)
            .resolvesTo(DimensionsStringFunDef.class, STRING)
            // Member/Tuple -> Numeric (3) is cheaper than -> String (4)
            .resolvesWithCost(3, DimensionsNumericFunDef.class, MEMBER)
            .resolvesWithCost(3, DimensionsNumericFunDef.class, TUPLE)
            .rejects(SET)          // Set does not convert to anything
            .rejects(DIMENSION)     // Dimension converts to Member/Tuple/Hierarchy/Level only
            .rejects(HIERARCHY)     // Hierarchy converts to Dimension/Member/Tuple only
            .rejects(LEVEL)         // Level converts to Dimension/Hierarchy/Set only
            .rejects()              // arity 0
            .rejects(NUMERIC, NUMERIC)   // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("numeric index in range",     "Dimensions(0)")
            .edgeCaseMdx("numeric index out of range", "Dimensions(100)")
            .edgeCaseMdx("numeric index negative",     "Dimensions(-1)")
            .edgeCaseMdx("string lookup, found",       "Dimensions(\"Geo\")")
            .edgeCaseMdx("string lookup, not found",   "Dimensions(\"ZZZ\")")

            // index 0 is [Measures], as in SSAS
            .value("Dimensions(0).Name", "Measures")
            .value("(Dimensions(\"Geo\") IS [Geo].[Geo])", "true")
            // a hierarchy is not its dimension
            .value("(Dimensions(\"Geo\") IS [Geo].Dimension)", "false")

            .dependsOn("Dimensions(0)")
            .dependsOn("Dimensions(\"Geo\")")

            .waive(FunctionContract.Promise.RESULT_SHAPE,
                    "returns a Hierarchy, not a set; the Set ResultStyle promise does not apply")

            .build();
}
