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

import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * The contract of the MDX function {@code Wtd(<Member>)}, a shortcut for
 * {@code PeriodsToDate(<Week level>, <Member>)}: the {@code XtdFunDef} of {@link MtdContract},
 * bound to {@code LevelType.TIME_WEEKS}.
 *
 * <p>The {@code [Time]} fixture (Year &gt; Quarter &gt; Month) has no Week level, so no case names a
 * Week member and RESULT and RESULT_SHAPE are waived. Known defect: {@code Wtd()} fails with an
 * internal error, because {@code XtdFunDef.getFirstTimeLevel} finds no {@code TIME_WEEKS} level in
 * the cube and throws {@code Util.badValue} instead of a message that names the missing level.
 */
public final class WtdContract {

    private WtdContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Wtd")
            .signatures("<Set> Wtd(<Member>)")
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
            .edgeCaseMdx("no argument (implicit current Time member)", "Wtd()")
            .edgeCaseMdx("member NULL",                                "Wtd(NULL)")

            .dependsOnKnownDefect("Wtd()",
                            "Wtd looks for a level of type TIME_WEEKS; [Time] has none, and"
                            + " XtdFunDef.getFirstTimeLevel answers with Util.badValue, an internal"
                            + " error, rather than saying the catalogue has no weekly level",
                            "[Time].[Time]")

            .waive(Promise.RESULT,
                    "[Time] has the levels Year, Quarter and Month and no Week level, so no Week"
                            + " member can be named; Wtd() has no value either, see the known defect"
                            + " on the dependency case")
            .waive(Promise.RESULT_SHAPE,
                    "[Time] has no Week level, so there is no member argument to compile, and"
                            + " Wtd() fails before a Calc exists (see the known defect on the"
                            + " dependency case)")

            .build();
}
