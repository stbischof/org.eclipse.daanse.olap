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
 * The contract of the MDX function {@code KPICurrentTimeMember}: {@code KPICurrentTimeMember(<String>)}
 * returns the current time member of the KPI with the given name.
 *
 * <p>Evaluation looks the name up in the cube's KPIs and parses the KPI's current-time-member string
 * into a Member; an unknown name raises an evaluation error. Result, dependencies and result shape
 * are waived because the fixture cube defines no KPI. The other KPI accessors ({@link KPIGoalContract},
 * {@link KPIStatusContract}, {@link KPITrendContract}, {@link KPIValueContract},
 * {@link KPIWeightContract}) have the same shape.
 */
public final class KPICurrentTimeMemberContract {

    private KPICurrentTimeMemberContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("KPICurrentTimeMember")
            .signatures("<Member> KPICurrentTimeMember(<String>)")
            .returns(MEMBER)
            .arity(1, 1)

            .resolvesTo(KPICurrentTimeMemberFunDef.class, STRING)
            .resolvesWithCost(2, KPICurrentTimeMemberFunDef.class, VALUE)    // Value -> String
            .resolvesWithCost(4, KPICurrentTimeMemberFunDef.class, MEMBER)   // Member -> String
            .resolvesWithCost(4, KPICurrentTimeMemberFunDef.class, TUPLE)    // Tuple -> String
            .rejects(NUMERIC)          // Numeric converts to Value/Logical/Integer, never String
            .rejects(SET)               // Set does not convert to anything
            .rejects()                  // arity 0
            .rejects(STRING, STRING)    // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("empty string",        "KPICurrentTimeMember(\"\")")
            .edgeCaseMdx("whitespace only",      "KPICurrentTimeMember(\"   \")")
            .edgeCaseMdx("special characters",   "KPICurrentTimeMember(\"[a]b&c\")")
            .edgeCaseMdx("Kpi NULL",             "KPICurrentTimeMember(NULL)")
            // an unknown name fails at evaluation, not at resolution
            .edgeCaseMdx("unknown Kpi name raises an evaluation error",
                    "KPICurrentTimeMember(\"NonExistentKpi\")")

            // the Coverage KPI of TestCatalogs names [Time].[All Time].[2024].[Q1].[Jan] here
            .value("(KPICurrentTimeMember(\"Coverage\") IS [Time].[All Time].[2024].[Q1].[Jan])", "true")
            .value("(KPICurrentTimeMember(\"Coverage\") IS [Time].[All Time].[2024].[Q1].[Feb])", "false")

            .dependsOn("KPICurrentTimeMember(\"Coverage\")")

            .scalarResultStyle("(KPICurrentTimeMember(\"Coverage\") IS [Time].[All Time].[2024].[Q1].[Jan])")

            .build();
}
