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
package org.eclipse.daanse.olap.function.def.leadlag;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.mdx.model.api.expression.operation.MethodOperationAtom;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * The contract of the MDX method {@code Lead}: {@code <Member>.Lead(<Numeric Expression>)} returns the
 * member that many positions further along the member's level; {@code m.Lead(n)} equals
 * {@code m.Lag(-n)}.
 *
 * <p>Shares {@code LeadLagFunDef} with {@link LagContract}: a NULL amount counts as 0. Lead passes the
 * amount on unchanged, so the {@code Integer.MIN_VALUE} guard of Lag (needed for the negation) plays no
 * part here.
 *
 * <p>While the known defect of the method call holds, no MDX case reaches the calc: the edge cases end
 * in the diagnosed validation error, so the NULL handling is stated from the code of
 * {@code LeadLagCalc}, not verified by a case.
 */
public final class LeadContract {

    private LeadContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Lead")
            .atom(MethodOperationAtom.class)
            .signatures("<Member> <Member>.Lead(<Numeric Expression>)")
            .returns(MEMBER)
            .arity(2, 2)

            .resolvesTo(LeadLagFunDef.class, MEMBER, NUMERIC)
            .resolvesWithCost(1, LeadLagFunDef.class, HIERARCHY, NUMERIC)   // Hierarchy -> Member
            .resolvesWithCost(2, LeadLagFunDef.class, DIMENSION, NUMERIC)   // Dimension -> Member
            .rejects(SET, NUMERIC)      // Set does not convert to Member
            .rejects(LEVEL, NUMERIC)     // Level does not convert to Member
            .rejects(MEMBER, STRING)     // String does not convert to Numeric
            .rejects()                   // arity 0
            .rejects(MEMBER)              // arity 1
            .rejects(MEMBER, NUMERIC, NUMERIC)   // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("zero lead",                 "[Geo].[All Geo].[North].Lead(0)")
            .edgeCaseMdx("positive lead within range", "[Geo].[All Geo].[North].Lead(1)")
            .edgeCaseMdx("negative lead (= lag)",      "[Geo].[All Geo].[South].Lead(-1)")
            .edgeCaseMdx("lead out of range",          "[Geo].[All Geo].[South].Lead(1)")
            .edgeCaseMdx("NULL amount counts as 0",    "[Geo].[All Geo].[North].Lead(NULL)")
            // Lead does not negate the amount; the value goes to getLeadMember unchanged
            .edgeCaseMdx("Integer.MIN_VALUE amount",   "[Geo].[All Geo].[North].Lead(-2147483648)")

            // North and South are neighbours on the same level, North first
            .value("([Geo].[All Geo].[North].Lead(0) IS [Geo].[All Geo].[North])", "true")
            .value("([Geo].[All Geo].[North].Lead(1) IS [Geo].[All Geo].[South])", "true")
            .value("([Geo].[All Geo].[South].Lead(-1) IS [Geo].[All Geo].[North])", "true")

            .dependsOn("[Geo].[All Geo].[North].Lead(1)")

            .waive(Promise.RESULT_SHAPE,
                    "returns a Member, not a set; the Set ResultStyle promise does not apply")

            .build();
}
