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
package org.eclipse.daanse.olap.function.def.order;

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
import static org.eclipse.daanse.olap.api.DataType.VALUE;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * {@code Order(<Set>, <Value>[, <Symbol>]...)} sorts a set by one or more keys, each with an
 * optional flag {@code ASC}, {@code DESC}, {@code BASC} or {@code BDESC} (default {@code ASC}).
 *
 * <p>The resolver walks the arguments: the first must convert to {@code SET}, each key to
 * {@code VALUE}, and an argument after a key is taken as its flag only if it is a
 * {@code SYMBOL}. Only a reserved word parses as {@code SYMBOL}. {@code VALUE} accepts scalars
 * for free and {@code MEMBER}/{@code TUPLE} at cost 4, but no set, level, hierarchy or dimension,
 * so a second set argument is rejected.
 */
public final class OrderContract {

    private OrderContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Order")
            .signatures("<Set> Order(<Set>, <Value>, <Symbol>)")
            .returns(SET)
            .arity(2, Integer.MAX_VALUE)
            .reservedWords("ASC", "DESC", "BASC", "BDESC")

            .resolvesTo(OrderFunDef.class, SET, VALUE)
            .resolvesTo(OrderFunDef.class, SET, NUMERIC)   // Numeric -> Value, free
            .resolvesTo(OrderFunDef.class, SET, STRING)    // String -> Value, free
            .resolvesWithCost(4, OrderFunDef.class, SET, MEMBER)   // Member -> Value
            .resolvesWithCost(4, OrderFunDef.class, SET, TUPLE)    // Tuple -> Value
            .resolvesTo(OrderFunDef.class, SET, VALUE, SYMBOL)
            .resolvesTo(OrderFunDef.class, SET, VALUE, VALUE)      // two keys, no explicit flag
            .rejects(SET, SET)          // Set does not convert to Value
            .rejects(SET, LEVEL)        // Level does not convert to Value
            .rejects(SET, HIERARCHY)    // Hierarchy does not convert to Value
            .rejects(SET, DIMENSION)    // Dimension does not convert to Value
            .rejects()                  // arity 0
            .rejects(SET)                // arity 1, no sort key

            .autoEdgeCases()
            .edgeCaseMdx("empty set",              "Order({}, 1)")
            .edgeCaseMdx("default ASC",             "Order([Geo].Members, [Geo].CurrentMember.Name)")
            .edgeCaseMdx("explicit ASC",            "Order([Geo].Members, [Geo].CurrentMember.Name, ASC)")
            .edgeCaseMdx("explicit DESC",           "Order([Geo].Members, [Geo].CurrentMember.Name, DESC)")
            .edgeCaseMdx("break hierarchy (BASC)",  "Order([Geo].Members, [Geo].CurrentMember.Name, BASC)")
            .edgeCaseMdx("two sort keys",
                    "Order([Geo].Members, [Geo].CurrentMember.Name, ASC, [Measures].[Amount], DESC)")
            // ALL is a reserved word of another function, so it parses as SYMBOL and resolves
            // as a sort flag; compileCall then rejects it with a diagnosed exception
            .edgeCaseMdx("symbol reserved by another function",
                    "Order([Geo].Members, [Geo].CurrentMember.Name, ALL)")

            .value("Count(Order([Geo].Members, [Geo].CurrentMember.Name))", "8")
            .value("Order([Geo].Members, [Geo].CurrentMember.Name).Item(0).Name", "All Geo")
            .value("Order([Geo].Members, [Geo].CurrentMember.Name, ASC).Item(0).Name", "All Geo")
            .value("Order([Geo].Members, [Geo].CurrentMember.Name, DESC).Item(0).Name", "All Geo")

            .dependsOn("Order([Geo].Members, [Geo].CurrentMember.Name)")
            .doesNotDependOn("Order([Geo].Members, [Measures].[Amount], DESC)",
                       "[Geo].[Geo]", "[Measures]")

            .resultStyle("Order([Geo].Members, [Geo].CurrentMember.Name)",
                         ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Order([Geo].Members, [Geo].CurrentMember.Name)",
                         ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Order([Geo].Members, [Geo].CurrentMember.Name)")

            .build();
}
