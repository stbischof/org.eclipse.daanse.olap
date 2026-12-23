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
package org.eclipse.daanse.olap.function.def.sum;

import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * The contract of the MDX function {@code Sum(<Set>[, <Numeric Expression>])}: the sum of a
 * numeric expression over a set. The expression defaults to the current measure. The sum over an
 * empty set is NULL, not {@code 0}. The result depends on whatever the value expression depends
 * on, except the set's own hierarchy.
 */
public final class SumContract {

    private SumContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Sum")
            .signatures("<Numeric Expression> Sum(<Set>, <Numeric Expression>)")
            .returns(NUMERIC)
            .arity(1, 2)

            .resolvesTo(SumFunDef.class, SET)
            .resolvesTo(SumFunDef.class, SET, NUMERIC)
            .resolvesWithCost(3, SumFunDef.class, SET, MEMBER)   // Member -> Numeric, cost 3
            .rejects(NUMERIC)
            .rejects()                                           // arity 0

            .autoEdgeCases()
            .edgeCaseMdx("empty set",              "Sum({})")
            .edgeCaseMdx("empty set with measure", "Sum({}, [Measures].[Amount])")
            .edgeCaseMdx("value expression zero",       "Sum([Geo].Members, 0)")
            .edgeCaseMdx("value expression negative",   "Sum([Geo].Members, -1)")
            .edgeCaseMdx("value expression fractional", "Sum([Geo].Members, 0.5)")
            // 8 x 1E308 overflows to Infinity; the cell has a value but cannot be formatted, so no value
            // is asserted
            .edgeCaseMdx("value expression 1E308",      "Sum([Geo].Members, 1E308)")
            .edgeCaseMdx("null value expression",  "Sum([Geo].Members, NULL)")

            .value("Sum({[Geo].[All Geo].[North], [Geo].[All Geo].[South]}, [Measures].[Amount])", "150")
            // a constant is evaluated once per member: [Geo].Members has 8 members
            .value("Sum([Geo].Members, -1)", "-8")
            .valueIsNull("Sum({})")
            .valueIsNull("Sum({}, [Measures].[Amount])")

            // the set's hierarchy is bound by the set; the literal measure fixes [Measures]
            .scalarDoesNotDependOn("Sum([Geo].Members, [Measures].[Amount])",
                             "[Geo].[Geo]", "[Measures]")
            // the implicit current measure depends on everything, so only the set's hierarchy drops out
            .scalarDoesNotDependOn("Sum([Geo].Members)", "[Geo].[Geo]")

            .waive(Promise.RESULT_SHAPE,
                    "returns a scalar; the set argument's result shape is Aggregate's business")
            .build();
}