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
package org.eclipse.daanse.olap.function.def.periodstodate;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.calc.ResultStyle.ITERABLE;
import static org.eclipse.daanse.olap.api.calc.ResultStyle.MUTABLE_LIST;

/**
 * {@code PeriodsToDate([<Level>[, <Member>]])} returns the periods from the first descendant of
 * the member's ancestor at the level up to the member itself. {@code Mtd}, {@code Qtd},
 * {@code Wtd} and {@code Ytd} are shortcuts with a fixed level.
 *
 * <p>Without a member the current member of the level's hierarchy is used, without a level the
 * cube's Time hierarchy. The call depends on that hierarchy; with an explicit member it depends
 * on nothing beyond its arguments.
 */
public final class PeriodsToDateContract {

    private PeriodsToDateContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("PeriodsToDate")
            .signatures("<Set> PeriodsToDate(<Level>, <Member>)")
            .returns(SET)
            .arity(0, 2)

            .resolvesTo(PeriodsToDateFunDef.class)                 // arity 0
            .resolvesTo(PeriodsToDateFunDef.class, LEVEL)
            .resolvesTo(PeriodsToDateFunDef.class, LEVEL, MEMBER)
            .resolvesWithCost(1, PeriodsToDateFunDef.class, MEMBER)      // Member -> Level
            .resolvesWithCost(3, PeriodsToDateFunDef.class, DIMENSION)   // Dimension -> Level
            .resolvesWithCost(1, PeriodsToDateFunDef.class, LEVEL, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, PeriodsToDateFunDef.class, LEVEL, DIMENSION)   // Dimension -> Member
            .rejects(SET)                 // Set does not convert to Level
            .rejects(NUMERIC)             // Numeric does not convert to Level
            .rejects(LEVEL, SET)          // Set does not convert to Member
            .rejects(LEVEL, STRING)       // String does not convert to Member
            .rejects(LEVEL, MEMBER, MEMBER)   // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("no arguments (implicit current Time member)", "PeriodsToDate()")
            .edgeCaseMdx("level only (implicit current member)",        "PeriodsToDate([Time].[Quarter])")
            .edgeCaseMdx("level and member",
                    "PeriodsToDate([Time].[Quarter], [Time].[All Time].[2023].[Q2])")
            .edgeCaseMdx("member NULL", "PeriodsToDate([Time].[Quarter], NULL)")

            // Q2 is itself at the Quarter level, so the range is the single member Q2
            .value("Count(PeriodsToDate([Time].[Quarter], [Time].[All Time].[2023].[Q2]))", "1")

            .dependsOn("PeriodsToDate([Time].[Quarter], [Time].[All Time].[2023].[Q2])")
            .dependsOn("PeriodsToDate()", "[Time].[Time]")

            .resultStyle("PeriodsToDate([Time].[Quarter], [Time].[All Time].[2023].[Q2])", MUTABLE_LIST, MUTABLE_LIST)
            .resultStyle("PeriodsToDate([Time].[Quarter], [Time].[All Time].[2023].[Q2])", ITERABLE, MUTABLE_LIST)
            .independentMutableList("PeriodsToDate([Time].[Quarter], [Time].[All Time].[2023].[Q2])")

            .build();
}
