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
package org.eclipse.daanse.olap.function.def.hierarchy.member;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * The contract of the MDX property {@code Current}: {@code <NamedSet>.Current} returns the current
 * tuple during an iteration through a named set.
 *
 * <p>The registered implementation is {@code NamedSetCurrentFunDef}; the {@code CurrentResolver} in
 * {@code dimension.current} is an unregistered stub. Resolution accepts any Set argument. The check
 * that the argument is a real named set ({@code WITH SET x AS ...}) happens when the call is
 * created and throws {@code NotANamedSetException}. Result, dependencies and result shape are waived
 * because the test kit evaluates single expressions and cannot declare a named set.
 */
public final class CurrentContract {

    private CurrentContract() {
    }

    private static final String NEEDS_A_REAL_NAMED_SET =
            "NamedSetCurrentFunDef.createCall requires args[0] to be a NamedSetExpression, that is a "
                    + "reference to WITH SET x AS ..., and Current has a value only during the iteration "
                    + "over that set. The test kit evaluates single expressions and cannot declare a "
                    + "named set.";

    public static final FunctionContract CONTRACT = FunctionContract.of("Current")
            .atom(PlainPropertyOperationAtom.class)
            .signatures("<Set>.Current")
            .returns(TUPLE)
            .arity(1, 1)

            .resolvesTo(NamedSetCurrentFunDef.class, SET)
            .resolvesWithCost(2, NamedSetCurrentFunDef.class, MEMBER)   // Member -> Set
            .resolvesWithCost(2, NamedSetCurrentFunDef.class, TUPLE)    // Tuple -> Set
            .resolvesWithCost(1, NamedSetCurrentFunDef.class, LEVEL)    // Level -> Set
            .rejects(DIMENSION)   // Dimension converts to Member/Hierarchy/Level, never Set
            .rejects(HIERARCHY)   // Hierarchy converts to Member/Dimension/Tuple, never Set
            .rejects(NUMERIC)
            .rejects()             // arity 0
            .rejects(SET, SET)     // arity 2

            .autoEdgeCases()
            // the named-set check runs at call creation, not at resolution
            .edgeCaseMdx("named set reference (documented gap)",
                    "WITH SET Regions AS [Geo].Members SELECT Regions.Current ON 0 FROM [Test]")

            .waive(Promise.RESULT, NEEDS_A_REAL_NAMED_SET)
            .waive(Promise.DEPENDENCIES, NEEDS_A_REAL_NAMED_SET)
            .waive(Promise.RESULT_SHAPE, NEEDS_A_REAL_NAMED_SET)

            .build();
}
