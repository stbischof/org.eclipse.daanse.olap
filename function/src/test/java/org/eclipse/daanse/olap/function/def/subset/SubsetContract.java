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
package org.eclipse.daanse.olap.function.def.subset;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code Subset(<Set>, <Start>[, <Count>])}: {@code Count}
 * tuples of the set from the zero-based position {@code Start}, or all remaining tuples without
 * {@code Count}.
 *
 * <p>A {@code NULL} or out-of-range {@code Start} and a {@code NULL} {@code Count} give the empty
 * set. {@code start + count} is clamped to the end of the set, also beyond {@code Integer.MAX_VALUE}.
 */
public final class SubsetContract {

    private SubsetContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Subset")
            .signatures("<Set> Subset(<Set>, <Numeric Expression>, <Numeric Expression>)")
            .returns(SET)
            .arity(2, 3)

            .resolvesTo(SubsetFunDef.class, SET, NUMERIC)
            .resolvesTo(SubsetFunDef.class, SET, NUMERIC, NUMERIC)
            .resolvesWithCost(2, SubsetFunDef.class, MEMBER, NUMERIC)   // Member -> Set
            .resolvesWithCost(1, SubsetFunDef.class, LEVEL, NUMERIC)    // Level -> Set
            .rejects(SET, STRING)              // String does not convert to Numeric
            .rejects(SET)                       // arity 1
            .rejects()                          // arity 0
            .rejects(SET, NUMERIC, NUMERIC, NUMERIC)   // arity 4

            .autoEdgeCases()
            .edgeCaseMdx("start 0, no count",     "Subset([Geo].Members, 0)")
            .edgeCaseMdx("start beyond end",       "Subset([Geo].Members, 100)")
            .edgeCaseMdx("start negative",         "Subset([Geo].Members, -1)")
            .edgeCaseMdx("start MIN_VALUE",        "Subset([Geo].Members, -2147483648)")
            .edgeCaseMdx("start NULL",             "Subset([Geo].Members, NULL)")
            .edgeCaseMdx("count beyond end",       "Subset([Geo].Members, 0, 100)")
            .edgeCaseMdx("count NULL",             "Subset([Geo].Members, 0, NULL)")
            .edgeCaseMdx("count MAX_VALUE",
                    "Subset([Geo].Members, 1, 2147483647)")

            .value("Count(Subset([Geo].Members, 0))", "8")
            .value("Count(Subset([Geo].Members, 1))", "7")
            .value("Subset([Geo].Members, 1).Item(0).Name", "North")
            .value("Count(Subset([Geo].Members, 0, 1))", "1")
            .value("Subset([Geo].Members, 0, 1).Item(0).Name", "All Geo")
            .value("Count(Subset([Geo].Members, 5))", "3")
            .value("Count(Subset([Geo].Members, NULL))", "0")
            // start + count beyond Integer.MAX_VALUE is clamped to the end of the set
            .value("Count(Subset([Geo].Members, 1, 2147483647))", "7")


            .dependsOn("Subset([Geo].Members, 0, 1)")

            .resultStyle("Subset([Geo].Members, 0, 1)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Subset([Geo].Members, 0, 1)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Subset([Geo].Members, 0, 1)")

            .build();
}
