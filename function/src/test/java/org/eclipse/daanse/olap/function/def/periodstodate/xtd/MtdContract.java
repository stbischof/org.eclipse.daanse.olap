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
package org.eclipse.daanse.olap.function.def.periodstodate.xtd;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.calc.ResultStyle.ITERABLE;
import static org.eclipse.daanse.olap.api.calc.ResultStyle.MUTABLE_LIST;


/**
 * The contract of the MDX function {@code Mtd(<Member>)}, a shortcut for
 * {@code PeriodsToDate(<Month level>, <Member>)}. {@code XtdFunDef} is bound to
 * {@code LevelType.TIME_MONTHS}; {@code Qtd}, {@code Wtd} and {@code Ytd} bind the other level types.
 *
 * <p>Without an argument the current member of the default Time hierarchy is used, and the call
 * depends on every Time hierarchy. An argument outside a Time dimension is refused when the call is
 * typed, not at resolution. The range runs from the first descendant, at the member's own level, of
 * the member's Month ancestor to the member. Month is the finest level of the {@code [Time]}
 * fixture, so a Month member yields the single-element list {@code [member]}.
 */
public final class MtdContract {

    private MtdContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Mtd")
            .signatures("<Set> Mtd(<Member>)")
            .returns(SET)
            .arity(0, 1)

            .resolvesTo(XtdFunDef.class)              // zero-arg: implicit current Time member
            .resolvesTo(XtdFunDef.class, MEMBER)
            .resolvesWithCost(1, XtdFunDef.class, HIERARCHY)   // Hierarchy -> Member (implicit CurrentMember)
            .resolvesWithCost(2, XtdFunDef.class, DIMENSION)   // Dimension -> Member
            .rejects(NUMERIC)          // Numeric does not convert to Member
            .rejects(SET)               // Set converts to nothing (convertFromSet always false)
            .rejects(LEVEL)              // Level converts to Dimension/Hierarchy/Set, never Member
            .rejects(MEMBER, MEMBER)    // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("no argument (implicit current Time member)", "Mtd()")
            .edgeCaseMdx("month-level member",  "Mtd([Time].[All Time].[2023].[Q1].[Feb])")
            .edgeCaseMdx("member NULL",         "Mtd(NULL)")

            .value("Count(Mtd([Time].[All Time].[2023].[Q1].[Feb]))", "1")

            // a fixed member: no dependency; without argument: the current member of every Time hierarchy
            .dependsOn("Mtd([Time].[All Time].[2023].[Q1].[Feb])")
            .dependsOn("Mtd()", "[Time].[Time]")

            .resultStyle("Mtd([Time].[All Time].[2023].[Q1].[Feb])", MUTABLE_LIST, MUTABLE_LIST)
            .resultStyle("Mtd([Time].[All Time].[2023].[Q1].[Feb])", ITERABLE, MUTABLE_LIST)
            .independentMutableList("Mtd([Time].[All Time].[2023].[Q1].[Feb])")

            .build();
}
