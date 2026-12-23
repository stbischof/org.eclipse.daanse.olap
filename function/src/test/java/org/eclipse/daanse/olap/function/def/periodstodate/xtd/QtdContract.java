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
 * The contract of the MDX function {@code Qtd(<Member>)}, a shortcut for
 * {@code PeriodsToDate(<Quarter level>, <Member>)}: the {@code XtdFunDef} of {@link MtdContract},
 * bound to {@code LevelType.TIME_QUARTERS}.
 *
 * <p>A Quarter member is already at the target level and yields the single-element list
 * {@code [member]}. A Month member yields the months of its quarter up to and including it.
 */
public final class QtdContract {

    private QtdContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Qtd")
            .signatures("<Set> Qtd(<Member>)")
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
            .edgeCaseMdx("no argument (implicit current Time member)", "Qtd()")
            .edgeCaseMdx("quarter-level member", "Qtd([Time].[All Time].[2023].[Q2])")
            .edgeCaseMdx("member NULL",          "Qtd(NULL)")

            .value("Count(Qtd([Time].[All Time].[2023].[Q2]))", "1")

            // a fixed member: no dependency; without argument: the current member of every Time hierarchy
            // Jan and Feb
            .value("Count(Qtd([Time].[All Time].[2023].[Q1].[Feb]))", "2")

            .dependsOn("Qtd([Time].[All Time].[2023].[Q2])")
            .dependsOn("Qtd()", "[Time].[Time]")

            .resultStyle("Qtd([Time].[All Time].[2023].[Q2])", MUTABLE_LIST, MUTABLE_LIST)
            .resultStyle("Qtd([Time].[All Time].[2023].[Q2])", ITERABLE, MUTABLE_LIST)
            .independentMutableList("Qtd([Time].[All Time].[2023].[Q2])")

            .build();
}
