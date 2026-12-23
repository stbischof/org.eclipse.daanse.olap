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
package org.eclipse.daanse.olap.function.def.hierarchize;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.SYMBOL;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code Hierarchize}: {@code Hierarchize(<Set>[, PRE | POST])} orders
 * a set by hierarchy position, parents before their children (PRE, the default) or after (POST).
 *
 * <p>The resolver declares {@code PRE} and {@code POST} as its own reserved words.
 */
public final class HierarchizeContract {

    private HierarchizeContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Hierarchize")
            .signatures("<Set> Hierarchize(<Set>, <Symbol>)")
            .returns(SET)
            .arity(1, 2)
            .reservedWords("PRE", "POST")

            .resolvesTo(HierarchizeFunDef.class, SET)
            .resolvesTo(HierarchizeFunDef.class, SET, SYMBOL)
            .resolvesWithCost(2, HierarchizeFunDef.class, MEMBER)   // Member -> Set
            .resolvesWithCost(1, HierarchizeFunDef.class, LEVEL)    // Level -> Set
            .rejects(NUMERIC)          // arity 1, not Set-convertible
            .rejects(SET, STRING)      // String does not convert to Symbol
            .rejects()                 // arity 0
            .rejects(SET, SYMBOL, SYMBOL)   // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("empty set",   "Hierarchize({})")
            .edgeCaseMdx("default PRE", "Hierarchize([Geo].Members)")
            .edgeCaseMdx("explicit PRE",  "Hierarchize([Geo].Members, PRE)")
            .edgeCaseMdx("explicit POST", "Hierarchize([Geo].Members, POST)")
            // ALL is a reserved word of Except, Intersect and Union, not of Hierarchize
            .edgeCaseMdx("symbol reserved by another function", "Hierarchize([Geo].Members, ALL)")

            // pairing a member with its own Parent makes the PRE/POST difference visible
            .value("Count(Hierarchize([Geo].Members))", "8")
            .value("IIf(Hierarchize({[Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent}, PRE).Item(0).Name = "
                   + "[Geo].[All Geo].[North].Parent.Name, \"YES\", \"NO\")", "YES")
            .value("IIf(Hierarchize({[Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent}, POST).Item(0).Name = "
                   + "[Geo].[All Geo].[North].Parent.Name, \"YES\", \"NO\")", "NO")
            // no symbol: the default is PRE
            .value("IIf(Hierarchize({[Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent}).Item(0).Name = "
                   + "[Geo].[All Geo].[North].Parent.Name, \"YES\", \"NO\")", "YES")

            .dependsOn("Hierarchize([Geo].Members)")
            .dependsOn("Hierarchize([Geo].Members, POST)")

            .resultStyle("Hierarchize([Geo].Members)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Hierarchize([Geo].Members)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Hierarchize([Geo].Members)")

            .build();
}
