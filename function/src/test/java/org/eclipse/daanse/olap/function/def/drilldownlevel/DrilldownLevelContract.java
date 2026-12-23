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
package org.eclipse.daanse.olap.function.def.drilldownlevel;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.EMPTY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.SYMBOL;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * {@code DrilldownLevel(<Set>[, <Level>])} and {@code DrilldownLevel(<Set>, , <Index>[, <Symbol>])}
 * drill the members of a set at a level, or at the deepest level present, down to their children.
 *
 * <p>Five overloads. Three use an {@code <Empty>} parameter for the elided Level of the
 * double-comma syntax, combined with an Index and/or the flag {@code INCLUDE_CALC_MEMBERS}. An
 * {@code <Empty>} argument matches only an {@code <Empty>} parameter; it converts to nothing.
 */
public final class DrilldownLevelContract {

    private DrilldownLevelContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("DrilldownLevel")
            .signatures(
                    "<Set> DrilldownLevel(<Set>)",
                    "<Set> DrilldownLevel(<Set>, <Level>)",
                    "<Set> DrilldownLevel(<Set>, <Empty>, <Numeric Expression>)",
                    "<Set> DrilldownLevel(<Set>, <Empty>, <Numeric Expression>, <Symbol>)",
                    "<Set> DrilldownLevel(<Set>, <Empty>, <Empty>, <Symbol>)",
                    // the symbol alone, after the level and after an omitted level, as SSAS takes it
                    "<Set> DrilldownLevel(<Set>, <Symbol>)",
                    "<Set> DrilldownLevel(<Set>, <Level>, <Symbol>)",
                    "<Set> DrilldownLevel(<Set>, <Empty>, <Symbol>)")
            .returns(SET)
            .arity(1, 4)
            .reservedWords("INCLUDE_CALC_MEMBERS")

            .resolvesTo(DrilldownLevelFunDef.class, SET)
            .resolvesTo(DrilldownLevelFunDef.class, SET, LEVEL)
            .resolvesTo(DrilldownLevelFunDef.class, SET, EMPTY, NUMERIC)
            .resolvesTo(DrilldownLevelFunDef.class, SET, EMPTY, NUMERIC, SYMBOL)
            .resolvesTo(DrilldownLevelFunDef.class, SET, EMPTY, EMPTY, SYMBOL)
            .resolvesWithCost(2, DrilldownLevelFunDef.class, MEMBER)          // Member -> Set
            .resolvesWithCost(1, DrilldownLevelFunDef.class, LEVEL)           // Level -> Set
            .resolvesWithCost(3, DrilldownLevelFunDef.class, SET, DIMENSION)  // Dimension -> Level
            .rejects(NUMERIC)              // arity 1, not Set-convertible
            .rejects(SET, STRING)          // arity 2, String does not convert to Level
            .rejects(SET, NUMERIC)         // an Index needs the elided-Level ", ," form
            .rejects(SET, LEVEL, NUMERIC)  // a real Level can't be combined with an Index
            .rejects()                     // arity 0
            .rejects(SET, EMPTY, NUMERIC, NUMERIC, SYMBOL)   // arity 5

            .autoEdgeCases()
            .edgeCaseMdx("no level or index",                     "DrilldownLevel([Geo].Members)")
            .edgeCaseMdx("with level",                            "DrilldownLevel([Geo].Members, [Geo].[All Geo].[North].Level)")
            .edgeCaseMdx("with index",                            "DrilldownLevel([Geo].Members, , 0)")
            .edgeCaseMdx("index one",                              "DrilldownLevel([Geo].Members, , 1)")
            .edgeCaseMdx("negative index",                        "DrilldownLevel([Geo].Members, , -1)")
            .edgeCaseMdx("index MAX_VALUE",                        "DrilldownLevel([Geo].Members, , 2147483647)")
            .edgeCaseMdx("index MIN_VALUE",                        "DrilldownLevel([Geo].Members, , -2147483648)")
            // a NULL index counts as out of range: the set is returned unchanged
            .edgeCaseMdx("index NULL",                             "DrilldownLevel([Geo].Members, , NULL)")
            .edgeCaseMdx("with index and INCLUDE_CALC_MEMBERS",   "DrilldownLevel([Geo].Members, , 0, INCLUDE_CALC_MEMBERS)")
            .edgeCaseMdx("INCLUDE_CALC_MEMBERS only",              "DrilldownLevel([Geo].Members, , , INCLUDE_CALC_MEMBERS)")
            // RECURSIVE is reserved by DrilldownMember and reserved words are global, so it
            // parses as a symbol. DrilldownLevelFunDef only compares the symbol with
            // INCLUDE_CALC_MEMBERS, so any other symbol silently means "no calculated members".
            .edgeCaseMdx("symbol reserved by another function",
                         "DrilldownLevel([Geo].Members, , 0, RECURSIVE)")
            .edgeCaseMdx("empty set",                              "DrilldownLevel({})")

            // without a Level the deepest level present is drilled; its members are leaves,
            // so the set is unchanged
            .value("Count(DrilldownLevel([Geo].Members))", "8")
            .value("SetToStr(DrilldownLevel([Geo].Members))", "{[Geo].[Geo].[All Geo], [Geo].[Geo].[North], "
                            + "[Geo].[Geo].[North].[A], [Geo].[Geo].[North].[B], "
                            + "[Geo].[Geo].[South], [Geo].[Geo].[South].[C], "
                            + "[Geo].[Geo].[South].[D], [Geo].[Geo].[South].[E]}")
            .value("Count(DrilldownLevel({}))", "0")
            .value("Count(DrilldownLevel([Geo].Members, , NULL))", "8")

            .dependsOn("DrilldownLevel([Geo].Members)")
            .dependsOn("DrilldownLevel([Geo].Members, [Geo].[All Geo].[North].Level)")

            .resultStyle("DrilldownLevel([Geo].Members)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("DrilldownLevel([Geo].Members)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("DrilldownLevel([Geo].Members)")

            .build();
}
