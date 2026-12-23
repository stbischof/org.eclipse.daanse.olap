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
 * The contract of the MDX function {@code KPIValue}: {@code KPIValue(<String>)} returns the value
 * member of the KPI with the given name.
 *
 * <p>Evaluation looks the name up in the cube's KPIs and parses the KPI's value string into a Member;
 * an unknown name raises an evaluation error. Result, dependencies and result shape are waived
 * because the fixture cube defines no KPI. The other KPI accessors have the same shape, see
 * {@link KPICurrentTimeMemberContract}.
 */
public final class KPIValueContract {

    private KPIValueContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("KPIValue")
            .signatures("<Member> KPIValue(<String>)")
            .returns(MEMBER)
            .arity(1, 1)

            .resolvesTo(KPIValueFunDef.class, STRING)
            .resolvesWithCost(2, KPIValueFunDef.class, VALUE)    // Value -> String
            .resolvesWithCost(4, KPIValueFunDef.class, MEMBER)   // Member -> String
            .resolvesWithCost(4, KPIValueFunDef.class, TUPLE)    // Tuple -> String
            .rejects(NUMERIC)          // Numeric converts to Value/Logical/Integer, never String
            .rejects(SET)               // Set does not convert to anything
            .rejects()                  // arity 0
            .rejects(STRING, STRING)    // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("empty string",        "KPIValue(\"\")")
            .edgeCaseMdx("whitespace only",      "KPIValue(\"   \")")
            .edgeCaseMdx("special characters",   "KPIValue(\"[a]b&c\")")
            .edgeCaseMdx("Kpi NULL",             "KPIValue(NULL)")
            // an unknown name fails at evaluation, not at resolution
            .edgeCaseMdx("unknown Kpi name raises an evaluation error", "KPIValue(\"NonExistentKpi\")")

            // the Coverage KPI of TestCatalogs names [Measures].[Amount] here
            .value("(KPIValue(\"Coverage\") IS [Measures].[Amount])", "true")
            .value("(KPIValue(\"Coverage\") IS [Measures].[Gaps])", "false")

            .dependsOn("KPIValue(\"Coverage\")")

            .scalarResultStyle("(KPIValue(\"Coverage\") IS [Measures].[Amount])")

            .build();
}
