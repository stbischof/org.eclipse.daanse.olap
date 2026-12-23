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
package org.eclipse.daanse.olap.function.def.descendants;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.SYMBOL;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * {@code Descendants(<Member>|<Set>[, <Level>|<Numeric Expression>[, <Symbol>]])} returns the
 * descendants of a member or of every member of a set, at a level or a depth, filtered by a flag.
 *
 * <p>Two resolvers with six overloads each, {@code DescendantsMemberResolver} and
 * {@code DescendantsSetResolver}, produce the same {@code DescendantsByLevelFunDef}. Only the set
 * resolver declares the flag words; reserved words count per atom, so both forms accept them.
 * With a level or depth and no flag the flag is {@code SELF}.
 */
public final class DescendantsContract {

    private DescendantsContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Descendants")
            .signatures(
                    "<Set> Descendants(<Member>)",
                    "<Set> Descendants(<Member>, <Level>)",
                    "<Set> Descendants(<Member>, <Level>, <Symbol>)",
                    "<Set> Descendants(<Member>, <Numeric Expression>)",
                    "<Set> Descendants(<Member>, <Numeric Expression>, <Symbol>)",
                    "<Set> Descendants(<Member>, <Empty>, <Symbol>)",
                    "<Set> Descendants(<Set>)",
                    "<Set> Descendants(<Set>, <Level>)",
                    "<Set> Descendants(<Set>, <Level>, <Symbol>)",
                    "<Set> Descendants(<Set>, <Numeric Expression>)",
                    "<Set> Descendants(<Set>, <Numeric Expression>, <Symbol>)",
                    "<Set> Descendants(<Set>, <Empty>, <Symbol>)")
            .returns(SET)
            .arity(1, 3)
            .reservedWords("SELF", "AFTER", "BEFORE", "BEFORE_AND_AFTER", "SELF_AND_AFTER",
                    "SELF_AND_BEFORE", "SELF_BEFORE_AFTER", "LEAVES")

            .resolvesTo(DescendantsByLevelFunDef.class, MEMBER)
            .resolvesTo(DescendantsByLevelFunDef.class, SET)
            .resolvesTo(DescendantsByLevelFunDef.class, MEMBER, LEVEL)
            .resolvesTo(DescendantsByLevelFunDef.class, SET, LEVEL)
            .resolvesTo(DescendantsByLevelFunDef.class, MEMBER, NUMERIC)
            .resolvesTo(DescendantsByLevelFunDef.class, SET, NUMERIC)
            .resolvesTo(DescendantsByLevelFunDef.class, MEMBER, LEVEL, SYMBOL)
            .resolvesTo(DescendantsByLevelFunDef.class, SET, LEVEL, SYMBOL)
            .resolvesTo(DescendantsByLevelFunDef.class, MEMBER, NUMERIC, SYMBOL)
            .resolvesTo(DescendantsByLevelFunDef.class, SET, NUMERIC, SYMBOL)
            .resolvesWithCost(1, DescendantsByLevelFunDef.class, HIERARCHY)   // Hierarchy -> Member
            .resolvesWithCost(2, DescendantsByLevelFunDef.class, DIMENSION)   // Dimension -> Member
            .resolvesWithCost(1, DescendantsByLevelFunDef.class, LEVEL)       // Level -> Set (no Member path)
            .resolvesWithCost(2, DescendantsByLevelFunDef.class, TUPLE)       // Tuple -> Set (no Member path)
            .rejects(NUMERIC)
            .rejects(STRING)
            .rejects(MEMBER, STRING)
            .rejects()                             // arity 0
            .rejects(MEMBER, LEVEL, SYMBOL, SYMBOL) // arity 4

            .autoEdgeCases()
            .edgeCaseMdx("member, no level or depth", "Descendants([Geo].[All Geo].[North])")
            .edgeCaseMdx("member at its own level",   "Descendants([Geo].[All Geo].[North], [Geo].[All Geo].[North].Level)")
            .edgeCaseMdx("explicit SELF flag",        "Descendants([Geo].[All Geo].[North], [Geo].[All Geo].[North].Level, SELF)")
            .edgeCaseMdx("BEFORE from a level above",
                         "Descendants([Geo].[All Geo].[North].Parent, [Geo].[All Geo].[North].Level, BEFORE)")
            .edgeCaseMdx("depth zero",                "Descendants([Geo].[All Geo].[North], 0)")
            .edgeCaseMdx("depth one",                  "Descendants([Geo].[All Geo].[North], 1)")
            .edgeCaseMdx("depth negative",             "Descendants([Geo].[All Geo].[North], -1)")
            .edgeCaseMdx("depth MAX_VALUE",            "Descendants([Geo].[All Geo].[North], 2147483647)")
            .edgeCaseMdx("depth MIN_VALUE",            "Descendants([Geo].[All Geo].[North], -2147483648)")
            // NULL resolves to (Member, Numeric) but keeps NullType; compiling it as a level is refused
            .edgeCaseMdx("depth NULL",                 "Descendants([Geo].[All Geo].[North], NULL)")
            .edgeCaseMdx("LEAVES with depth",          "Descendants([Geo].[All Geo].[North], 0, LEAVES)")
            // RECURSIVE is reserved by DrilldownMember and reserved words are global, so it
            // parses as a symbol.
            .edgeCaseMdx("symbol reserved by another function",
                         "Descendants([Geo].[All Geo].[North], [Geo].[All Geo].[North].Level, RECURSIVE)")
            .edgeCaseMdx("null member",                "Descendants([Geo].[All Geo].[North].Parent.Parent)")
            .edgeCaseMdx("set of members",             "Descendants([Geo].Members, [Geo].[All Geo].[North].Level)")
            .edgeCaseMdx("empty set",                  "Descendants({}, [Geo].[All Geo].[North].Level)")

            // default flag SELF: a member at the given level yields only itself
            .value("Count(Descendants([Geo].[All Geo].[North], [Geo].[All Geo].[North].Level))", "1")
            .value("Count(Descendants([Geo].[All Geo].[North].Parent, [Geo].[All Geo].[North].Level))", "2")
            .value("SetToStr(Descendants([Geo].[All Geo].[North].Parent, [Geo].[All Geo].[North].Level))",
                   "{[Geo].[Geo].[North], [Geo].[Geo].[South]}")

            // An empty level cuts at the member's own level: North together with its cities, and nothing lies
            // between North and its own level.
            .value("Count(Descendants([Geo].[All Geo].[North], , SELF))", "1")
            .value("Count(Descendants([Geo].[All Geo].[North], , AFTER))", "2")
            .value("Count(Descendants([Geo].[All Geo].[North], , SELF_AND_AFTER))", "3")
            .value("Count(Descendants([Geo].[All Geo].[North], , BEFORE))", "0")

            .dependsOn("Descendants([Geo].[All Geo].[North].Parent, [Geo].[All Geo].[North].Level)")
            .dependsOn("Descendants([Geo].Members, [Geo].[All Geo].[North].Level)")

            .resultStyle("Descendants([Geo].[All Geo].[North].Parent, [Geo].[All Geo].[North].Level)",
                         ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Descendants([Geo].[All Geo].[North].Parent, [Geo].[All Geo].[North].Level)",
                         ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Descendants([Geo].[All Geo].[North].Parent, [Geo].[All Geo].[North].Level)")

            .build();
}
