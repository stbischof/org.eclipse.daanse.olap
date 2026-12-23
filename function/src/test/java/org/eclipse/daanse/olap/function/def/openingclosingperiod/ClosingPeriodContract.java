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
package org.eclipse.daanse.olap.function.def.openingclosingperiod;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;

/**
 * {@code ClosingPeriod([<Level>[, <Member>]])} and {@code ClosingPeriod(<Member>)} return the last
 * descendant of a member at a level.
 *
 * <p>Four overloads share {@code OpeningClosingPeriodFunDef}, as does {@link OpeningPeriodContract}.
 * The resolver takes the first overload that matches and does not compare conversion costs, so
 * {@code (Member)} is declared before {@code (Level)}: a member converts to a level at cost 1,
 * a level never converts to a member. The one-argument {@code (Member)} form uses the level
 * below the member. A hierarchy or dimension argument also resolves to {@code (Member)}, but
 * only an argument of a member type is compiled as a member: a hierarchy or dimension is
 * compiled like the {@code (Level)} form. The forms without a member use the current member of
 * the cube's Time hierarchy.
 */
public final class ClosingPeriodContract {

    private ClosingPeriodContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("ClosingPeriod")
            .signatures(
                    "<Member> ClosingPeriod()",
                    "<Member> ClosingPeriod(<Member>)",
                    "<Member> ClosingPeriod(<Level>)",
                    "<Member> ClosingPeriod(<Level>, <Member>)")
            .returns(MEMBER)
            .arity(0, 2)

            .resolvesTo(OpeningClosingPeriodFunDef.class)                 // arity 0
            .resolvesTo(OpeningClosingPeriodFunDef.class, MEMBER)
            .resolvesTo(OpeningClosingPeriodFunDef.class, LEVEL)
            .resolvesTo(OpeningClosingPeriodFunDef.class, LEVEL, MEMBER)
            .resolvesWithCost(1, OpeningClosingPeriodFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, OpeningClosingPeriodFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(SET)          // Set converts to neither Member nor Level
            .rejects(NUMERIC)
            .rejects(MEMBER, MEMBER, MEMBER)   // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("no arguments (implicit current Time member)", "ClosingPeriod()")
            .edgeCaseMdx("member only",         "ClosingPeriod([Geo].[All Geo].[North].Parent)")
            .edgeCaseMdx("member one level above the leaves", "ClosingPeriod([Geo].[All Geo].[North])")
            .edgeCaseMdx("level and member",    "ClosingPeriod([Geo].[All Geo].[North].Level, [Geo].[All Geo].[North].Parent)")

            // the children of All Geo are North, South; the last one is South. The (Member) form
            // descends one level below its member and gives the same result.
            .value("(ClosingPeriod([Geo].[All Geo].[North].Level, [Geo].[All Geo].[North].Parent) IS [Geo].[All Geo].[South])", "true")
            .value("(ClosingPeriod([Geo].[All Geo].[North].Parent) IS [Geo].[All Geo].[South])", "true")
            // North has children (A, B), so the result is not the null member
            .value("(ClosingPeriod([Geo].[All Geo].[North]) IS [Geo].[All Geo].[North].Parent.Parent)", "false")

            .dependsOn("ClosingPeriod([Geo].[All Geo].[North].Level, [Geo].[All Geo].[North].Parent)")

            .scalarResultStyle("(ClosingPeriod([Geo].[All Geo].[North].Level, [Geo].[All Geo].[North].Parent) IS [Geo].[All Geo].[South])")
            .build();
}
