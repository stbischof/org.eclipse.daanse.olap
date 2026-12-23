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
package org.eclipse.daanse.olap.function.def.member.namedsetcurrentordinal;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * {@code <NamedSet>.CurrentOrdinal} returns the zero-based ordinal of the current iteration
 * through a named set.
 *
 * <p>Resolution accepts any {@code SET}. {@code createCall} then requires the argument to be a
 * {@code NamedSetExpression}, which only a reference to a {@code WITH SET} definition produces,
 * and throws {@code NotANamedSetException} otherwise. RESULT, DEPENDENCIES and RESULT_SHAPE are
 * waived because the test kit evaluates a single expression and cannot declare a
 * {@code WITH SET} beside it.
 */
public final class CurrentOrdinalContract {

    private CurrentOrdinalContract() {
    }

    private static final String NEEDS_A_REAL_NAMED_SET =
            "NamedSetCurrentOrdinalFunDef.createCall requires a NamedSetExpression, that is a reference"
                    + " to a WITH SET definition. The test kit evaluates one expression as the formula of"
                    + " a calculated member and cannot declare a named set beside it.";

    public static final FunctionContract CONTRACT = FunctionContract.of("CurrentOrdinal")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Set>.CurrentOrdinal")
            .returns(INTEGER)
            .arity(1, 1)

            .resolvesTo(NamedSetCurrentOrdinalFunDef.class, SET)
            .resolvesWithCost(2, NamedSetCurrentOrdinalFunDef.class, MEMBER)   // Member -> Set
            .resolvesWithCost(2, NamedSetCurrentOrdinalFunDef.class, TUPLE)    // Tuple -> Set
            .resolvesWithCost(1, NamedSetCurrentOrdinalFunDef.class, LEVEL)    // Level -> Set
            .rejects(DIMENSION)   // Dimension converts to Member/Tuple/Hierarchy/Level, never Set
            .rejects(HIERARCHY)   // Hierarchy converts to Member/Dimension/Tuple, never Set
            .rejects(NUMERIC)
            .rejects()             // arity 0
            .rejects(SET, SET)     // arity 2

            .autoEdgeCases()
            // a statement cannot be the formula of the calculated member the test kit builds, so this
            // never reaches CurrentOrdinal
            .edgeCaseMdx(
                    "whole statement, not an expression: taken as a string literal, function not reached",
                    "WITH SET Regions AS [Geo].Members SELECT Regions.CurrentOrdinal ON 0 FROM [Test]")

            .waive(Promise.RESULT, NEEDS_A_REAL_NAMED_SET)
            .waive(Promise.DEPENDENCIES, NEEDS_A_REAL_NAMED_SET)
            .waive(Promise.RESULT_SHAPE, NEEDS_A_REAL_NAMED_SET)

            .build();
}
