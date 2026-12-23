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
package org.eclipse.daanse.olap.function.def.lastperiods;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code LastPeriods}: {@code LastPeriods(<Index>[, <Member>])} returns
 * Index members of the member's level, ending at the member; a negative Index starts at the member
 * and counts forward.
 *
 * <p>Without a Member the current member of the cube's time hierarchy, here {@code [Time]}, is used.
 * An Index of 0 or NULL, or a null member, yields the empty set; an Index of 1 or -1 yields just the
 * member.
 */
public final class LastPeriodsContract {

    private LastPeriodsContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("LastPeriods")
            .signatures("<Set> LastPeriods(<Numeric Expression>, <Member>)")
            .returns(SET)
            .arity(1, 2)                          // the second parameter is optional

            .resolvesTo(LastPeriodsFunDef.class, NUMERIC)
            .resolvesTo(LastPeriodsFunDef.class, NUMERIC, MEMBER)
            .resolvesTo(LastPeriodsFunDef.class, INTEGER)          // Integer -> Numeric, free
            .resolvesWithCost(1, LastPeriodsFunDef.class, NUMERIC, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, LastPeriodsFunDef.class, NUMERIC, DIMENSION)   // Dimension -> Member
            .rejects(SET)                  // Set does not convert to Numeric
            .rejects(NUMERIC, SET)         // Set does not convert to Member
            .rejects()                     // arity 0
            .rejects(NUMERIC, MEMBER, MEMBER)   // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("index zero",                 "LastPeriods(0, [Geo].[All Geo].[North])")
            .edgeCaseMdx("index one",                   "LastPeriods(1, [Geo].[All Geo].[North])")
            .edgeCaseMdx("index negative one",          "LastPeriods(-1, [Geo].[All Geo].[North])")
            .edgeCaseMdx("index NULL",                  "LastPeriods(NULL, [Geo].[All Geo].[North])")
            .edgeCaseMdx("index beyond the start",      "LastPeriods(1000, [Geo].[All Geo].[South])")
            .edgeCaseMdx("negative index beyond the end", "LastPeriods(-1000, [Geo].[All Geo].[North])")
            .edgeCaseMdx("null member",                 "LastPeriods(2, [Geo].[All Geo].[North].Parent.Parent)")
            .edgeCaseMdx("default member (Time.CurrentMember)", "LastPeriods(3)")

            // North and South are neighbours on one level; any level serves as the period axis
            .value("Count(LastPeriods(0, [Geo].[All Geo].[North]))",   "0")
            .value("Count(LastPeriods(1, [Geo].[All Geo].[North]))",   "1")
            .value("Count(LastPeriods(NULL, [Geo].[All Geo].[North]))", "0")
            .value("SetToStr(LastPeriods(2, [Geo].[All Geo].[South]))", "{[Geo].[Geo].[North], [Geo].[Geo].[South]}")
            .value("SetToStr(LastPeriods(-2, [Geo].[All Geo].[North]))", "{[Geo].[Geo].[North], [Geo].[Geo].[South]}")
            // running past the start of the level clamps to its first member (past the end: to its last)
            .value("SetToStr(LastPeriods(1000, [Geo].[All Geo].[South]))", "{[Geo].[Geo].[North], [Geo].[Geo].[South]}")
            // one argument: the current member of [Time], which is its All member
            .value("Count(LastPeriods(1))", "1")


            .dependsOn("LastPeriods(2, [Geo].[All Geo].[South])")

            .resultStyle("LastPeriods(2, [Geo].[All Geo].[South])", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("LastPeriods(2, [Geo].[All Geo].[South])", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("LastPeriods(2, [Geo].[All Geo].[South])")

            .build();
}
