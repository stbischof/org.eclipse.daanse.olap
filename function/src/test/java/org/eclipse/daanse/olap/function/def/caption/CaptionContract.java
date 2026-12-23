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
package org.eclipse.daanse.olap.function.def.caption;
import org.eclipse.daanse.olap.function.def.caption.dimension.CaptionFunDef;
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
 * {@code <Dimension|Hierarchy|Level|Member>.Caption} returns the caption of an element.
 *
 * <p>Four resolvers, one per category and each with its own {@code CaptionFunDef}, share the
 * atom {@code Caption}. For every category the exact overload (cost 0) is strictly cheaper than
 * any overload reachable by conversion, so resolution is unambiguous.
 *
 * <p>TestCatalogs sets no caption, so
 * every caption falls back to the element's name ({@code OlapElementBase.getCaption},
 * {@code MemberBase.getCaption}).
 */
public final class CaptionContract {

    private CaptionContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Caption")
            .atom(PlainPropertyOperationAtom.class)
            .signatures(
                    "<Dimension>.Caption",
                    "<Hierarchy>.Caption",
                    "<Level>.Caption",
                    "<Member>.Caption")
            .returns(STRING)
            .arity(1, 1)

            .resolvesTo(CaptionFunDef.class, DIMENSION)
            .resolvesTo(org.eclipse.daanse.olap.function.def.caption.hierarchy.CaptionFunDef.class, HIERARCHY)
            .resolvesTo(org.eclipse.daanse.olap.function.def.caption.level.CaptionFunDef.class, LEVEL)
            .resolvesTo(org.eclipse.daanse.olap.function.def.caption.member.CaptionFunDef.class, MEMBER)
            .rejects(SET)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects(TUPLE)      // Tuple converts to Set/Numeric/String/Value only
            .rejects()            // arity 0
            .rejects(MEMBER, MEMBER)   // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("hierarchy/dimension reference", "[Geo].Caption")
            .edgeCaseMdx("member reference",               "[Geo].[All Geo].[North].Caption")
            .edgeCaseMdx("level reference",                "[Geo].[All Geo].[North].Level.Caption")

            // TestCatalogs sets no caption, so each caption is the element name
            .value("[Geo].Caption", "Geo")
            .value("[Geo].[All Geo].[North].Caption", "North")
            .value("[Geo].[All Geo].[North].Level.Caption", "Region")

            .scalarDependsOn("[Geo].[All Geo].[North].Caption")
            .scalarDependsOn("[Geo].[All Geo].[North].Level.Caption")

            .scalarResultStyle("[Geo].[All Geo].[North].Caption")

            .build();
}
