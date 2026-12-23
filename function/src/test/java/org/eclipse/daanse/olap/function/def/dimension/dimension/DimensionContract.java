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
package org.eclipse.daanse.olap.function.def.dimension.dimension;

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
import org.eclipse.daanse.olap.function.def.dimension.hierarchy.DimensionOfHierarchyFunDef;
import org.eclipse.daanse.olap.function.def.dimension.level.DimensionOfLevelFunDef;
import org.eclipse.daanse.olap.function.def.dimension.member.DimensionOfMemberFunDef;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * {@code <Dimension|Hierarchy|Level|Member>.Dimension} returns the dimension of an element.
 *
 * <p>Four resolvers, one per category, share the atom {@code Dimension}. For every category the
 * exact overload (cost 0) is strictly cheaper than any overload reachable by conversion, so
 * resolution is unambiguous. {@code SET}, {@code TUPLE}, {@code NUMERIC} and {@code STRING}
 * convert to none of the four.
 *
 * <p>Known defect: the MDX parser treats {@code .Dimension} as a reserved token and rejects
 * these expressions, so no MDX case reaches the function: the value and dependency cases are
 * recorded defects, and the edge cases pass on the string literal the formula falls back to.
 */
public final class DimensionContract {

    private DimensionContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Dimension")
            .atom(PlainPropertyOperationAtom.class)
            .signatures(
                    "<Dimension>.Dimension",
                    "<Hierarchy>.Dimension",
                    "<Level>.Dimension",
                    "<Member>.Dimension")
            .returns(DIMENSION)
            .arity(1, 1)

            .resolvesTo(DimensionOfDimensionFunDef.class, DIMENSION)
            .resolvesTo(DimensionOfHierarchyFunDef.class, HIERARCHY)
            .resolvesTo(DimensionOfLevelFunDef.class, LEVEL)
            .resolvesTo(DimensionOfMemberFunDef.class, MEMBER)
            .rejects(SET)          // Set does not convert to anything
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects(TUPLE)         // Tuple converts to Set/Numeric/String/Value only
            .rejects()              // arity 0
            .rejects(MEMBER, MEMBER)   // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("dimension reference", "[Geo].Dimension.Dimension")
            .edgeCaseMdx("hierarchy reference",  "[Geo].Dimension")
            .edgeCaseMdx("level reference",      "[Geo].[All Geo].[North].Level.Dimension")
            .edgeCaseMdx("member reference",     "[Geo].[All Geo].[North].Dimension")

            .value("([Geo].[All Geo].[North].Dimension IS [Geo].Dimension)", "true")
            .value("([Geo].[All Geo].[North].Level.Dimension IS [Geo].Dimension)", "true")
            .value("([Geo].Dimension.Dimension IS [Geo].Dimension)", "true")

            .dependsOn("[Geo].[All Geo].[North].Dimension")

            .waive(Promise.RESULT_SHAPE,
                    "returns a Dimension, not a set; the Set ResultStyle promise does not apply")

            .build();
}
