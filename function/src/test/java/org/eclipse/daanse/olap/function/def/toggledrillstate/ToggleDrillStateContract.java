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
package org.eclipse.daanse.olap.function.def.toggledrillstate;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.SYMBOL;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code ToggleDrillState(<Set1>, <Set2>[, RECURSIVE])}:
 * toggles the drill state of every member of {@code Set1} that is also in {@code Set2}.
 *
 * <p>Each tuple of {@code Set1} is kept. For a tuple whose member is in {@code Set2}, the next
 * tuple of {@code Set1} decides: if it is a descendant, the member counts as drilled down and its
 * descendants are skipped (collapse); otherwise its children are appended (expand).
 *
 * <p>The signature declares the {@code RECURSIVE} overload, but {@code compileCall} rejects every
 * 3-argument call with an {@code OlapRuntimeException} ("'RECURSIVE' is not supported").
 */
public final class ToggleDrillStateContract {

    private ToggleDrillStateContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("ToggleDrillState")
            .signatures("<Set> ToggleDrillState(<Set>, <Set>, <Symbol>)")
            .returns(SET)
            .arity(2, 3)
            .reservedWords("RECURSIVE")

            .resolvesTo(ToggleDrillStateFunDef.class, SET, SET)
            .resolvesTo(ToggleDrillStateFunDef.class, SET, SET, SYMBOL)
            .resolvesWithCost(2, ToggleDrillStateFunDef.class, MEMBER, SET)   // Member -> Set
            .resolvesWithCost(1, ToggleDrillStateFunDef.class, LEVEL, SET)    // Level -> Set
            .rejects(DIMENSION, SET)   // Dimension does not convert to Set
            .rejects(SET)               // arity 1
            .rejects()                  // arity 0
            .rejects(SET, SET, STRING)  // String does not convert to Symbol
            .rejects(SET, SET, SYMBOL, SYMBOL)   // arity 4

            .autoEdgeCases()
            .edgeCaseMdx("both sets empty",   "ToggleDrillState({}, {})")
            .edgeCaseMdx("first set empty",   "ToggleDrillState({}, [Geo].Members)")
            .edgeCaseMdx("second set empty",  "ToggleDrillState([Geo].Members, {})")
            .edgeCaseMdx("with RECURSIVE",
                    "ToggleDrillState([Geo].Members, [Geo].Members, RECURSIVE)")
            // the parser cannot read ALL as an argument, so the formula is taken as a string literal and
            // ToggleDrillState is never called
            .edgeCaseMdx("ALL is not readable by the parser",
                    "ToggleDrillState([Geo].Members, [Geo].Members, ALL)")

            .value("Count(ToggleDrillState([Geo].Members, {}))", "8")
            .value("Count(ToggleDrillState({}, [Geo].Members))", "0")
            .value("SetToStr(ToggleDrillState([Geo].Members, {}))", "{[Geo].[Geo].[All Geo], [Geo].[Geo].[North], "
                            + "[Geo].[Geo].[North].[A], [Geo].[Geo].[North].[B], "
                            + "[Geo].[Geo].[South], [Geo].[Geo].[South].[C], "
                            + "[Geo].[Geo].[South].[D], [Geo].[Geo].[South].[E]}")
            // expand: All has no following descendant, so its two children are appended
            .value("Count(ToggleDrillState({[Geo].[All Geo].[North].Parent}, {[Geo].[All Geo].[North].Parent}))", "3")
            // collapse: North follows All as its descendant, so North and South are skipped
            .value("Count(ToggleDrillState({[Geo].[All Geo].[North].Parent, [Geo].[All Geo].[North], [Geo].[All Geo].[South]}, "
                    + "{[Geo].[All Geo].[North].Parent}))", "1")

            .dependsOn("ToggleDrillState([Geo].Members, {})")

            .resultStyle("ToggleDrillState([Geo].Members, {})", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("ToggleDrillState([Geo].Members, {})", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("ToggleDrillState([Geo].Members, {})")

            .build();
}
