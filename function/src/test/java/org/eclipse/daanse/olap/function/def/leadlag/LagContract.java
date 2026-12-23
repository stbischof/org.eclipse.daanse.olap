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
 * The contract of the MDX method {@code Lag}: {@code <Member>.Lag(<Numeric Expression>)} returns the
 * member that many positions back on the member's level; {@code m.Lag(n)} equals {@code m.Lead(-n)}.
 *
 * <p>{@code Lag} and {@code Lead} share {@code LeadLagFunDef}, which picks the sign from the name of
 * the resolved atom. A NULL amount counts as 0. {@code Integer.MIN_VALUE} is guarded against
 * overflow on negation. The out-of-range result (clamp or null member) is not asserted.
 *
 * <p>While the known defect of the method call holds, no MDX case reaches the calc: the edge cases end
 * in the diagnosed validation error, so the NULL and {@code Integer.MIN_VALUE} handling is stated from
 * the code of {@code LeadLagCalc}, not verified by a case.
 */
public final class LagContract {

    private LagContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Lag")
            .atom(MethodOperationAtom.class)
            .signatures("<Member> <Member>.Lag(<Numeric Expression>)")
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
            .edgeCaseMdx("zero lag",                 "[Geo].[All Geo].[North].Lag(0)")
            .edgeCaseMdx("positive lag within range", "[Geo].[All Geo].[South].Lag(1)")
            .edgeCaseMdx("negative lag (= lead)",     "[Geo].[All Geo].[North].Lag(-1)")
            .edgeCaseMdx("lag out of range",          "[Geo].[All Geo].[North].Lag(1)")
            .edgeCaseMdx("NULL amount counts as 0",   "[Geo].[All Geo].[North].Lag(NULL)")
            // negating Integer.MIN_VALUE would overflow; the calc guards it
            .edgeCaseMdx("Integer.MIN_VALUE amount",  "[Geo].[All Geo].[North].Lag(-2147483648)")

            // North and South are neighbours on the same level, North first
            .value("([Geo].[All Geo].[North].Lag(0) IS [Geo].[All Geo].[North])", "true")
            .value("([Geo].[All Geo].[South].Lag(1) IS [Geo].[All Geo].[North])", "true")
            .value("([Geo].[All Geo].[North].Lag(-1) IS [Geo].[All Geo].[South])", "true")

            .dependsOn("[Geo].[All Geo].[North].Lag(1)")

            .waive(Promise.RESULT_SHAPE,
                    "returns a Member, not a set; the Set ResultStyle promise does not apply")

            .build();
}
