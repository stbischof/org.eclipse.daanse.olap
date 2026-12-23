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
package org.eclipse.daanse.olap.function.def.kpi;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;
import static org.eclipse.daanse.olap.api.DataType.VALUE;


/**
 * The contract of the MDX function {@code KPIWeight}: {@code KPIWeight(<String>)} returns the weight
 * member of the KPI with the given name.
 *
 * <p>Evaluation looks the name up in the cube's KPIs and parses the KPI's weight string into a Member;
 * an unknown name raises an evaluation error. Result, dependencies and result shape are waived
 * because the fixture cube defines no KPI. The other KPI accessors have the same shape, see
 * {@link KPICurrentTimeMemberContract}.
 */
public final class KPIWeightContract {

    private KPIWeightContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("KPIWeight")
            .signatures("<Member> KPIWeight(<String>)")
            .returns(MEMBER)
            .arity(1, 1)

            .resolvesTo(KPIWeightFunDef.class, STRING)
            .resolvesWithCost(2, KPIWeightFunDef.class, VALUE)    // Value -> String
            .resolvesWithCost(4, KPIWeightFunDef.class, MEMBER)   // Member -> String
            .resolvesWithCost(4, KPIWeightFunDef.class, TUPLE)    // Tuple -> String
            .rejects(NUMERIC)          // Numeric converts to Value/Logical/Integer, never String
            .rejects(SET)               // Set does not convert to anything
            .rejects()                  // arity 0
            .rejects(STRING, STRING)    // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("empty string",        "KPIWeight(\"\")")
            .edgeCaseMdx("whitespace only",      "KPIWeight(\"   \")")
            .edgeCaseMdx("special characters",   "KPIWeight(\"[a]b&c\")")
            .edgeCaseMdx("Kpi NULL",             "KPIWeight(NULL)")
            // an unknown name fails at evaluation, not at resolution
            .edgeCaseMdx("unknown Kpi name raises an evaluation error", "KPIWeight(\"NonExistentKpi\")")

            // the Coverage KPI of TestCatalogs names [Measures].[Gaps] here
            .value("(KPIWeight(\"Coverage\") IS [Measures].[Gaps])", "true")
            .value("(KPIWeight(\"Coverage\") IS [Measures].[Amount])", "false")

            .dependsOn("KPIWeight(\"Coverage\")")

            .scalarResultStyle("(KPIWeight(\"Coverage\") IS [Measures].[Gaps])")

            .build();
}
