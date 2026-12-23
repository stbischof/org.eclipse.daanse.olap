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
package org.eclipse.daanse.olap.function.def.set.setitem;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;

import org.eclipse.daanse.mdx.model.api.expression.operation.MethodOperationAtom;
import org.eclipse.daanse.olap.function.def.tupleitem.TupleItemFunDef;

/**
 * The contract of the MDX method {@code Item}: {@code <Set>.Item(<Index>)},
 * {@code <Set>.Item(<String>, ...)} and {@code <Tuple>.Item(<Index>)}.
 *
 * <p>Three resolvers share one {@code MethodOperationAtom}. {@code SetItemFunDef} returns a member
 * or tuple by position, or by name with one String per hierarchy of the set; any other String
 * count is rejected. {@code TupleItemFunDef} returns a member by position. Member -&gt; Tuple costs
 * 1 and Member -&gt; Set costs 2, so a Member or Tuple receiver resolves to {@code TupleItemFunDef}.
 * Level converts only to Set; Dimension and Hierarchy convert only to Tuple.
 *
 * <p>Level -&gt; Set resolves (cost 1) but the resolver never materializes the set;
 * {@code SetItemFunDef.validateArgument} turns the Level into {@code <Level>.Members}, so {@code <Level>.Item(n)} is
 * the n-th member of the level instead of a Level reaching the {@code (SetType)} cast of
 * {@code SetItemFunDef.getResultType}.
 */
public final class ItemContract {

    private ItemContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Item")
            .atom(MethodOperationAtom.class)
            .signatures(
                    "<Member> <Set>.Item(<Numeric Expression>)",
                    "<Tuple> <Set>.Item(<String>)",
                    "<Member> <Tuple>.Item(<Numeric Expression>)")
            .arity(2, Integer.MAX_VALUE)

            .resolvesTo(SetItemFunDef.class, SET, NUMERIC)
            .resolvesTo(SetItemFunDef.class, SET, STRING)
            .resolvesTo(TupleItemFunDef.class, TUPLE, NUMERIC)
            .resolvesWithCost(1, SetItemFunDef.class, LEVEL, NUMERIC)        // Level -> Set only
            .resolvesWithCost(1, TupleItemFunDef.class, MEMBER, NUMERIC)     // Member -> Tuple beats -> Set
            .resolvesWithCost(1, TupleItemFunDef.class, HIERARCHY, NUMERIC)  // Hierarchy -> Tuple only
            .resolvesWithCost(2, TupleItemFunDef.class, DIMENSION, NUMERIC)  // Dimension -> Tuple only
            .rejects(NUMERIC, NUMERIC)     // Numeric converts to neither Set nor Tuple
            .rejects()                     // arity 0
            .rejects(SET)                  // arity 1, an Index/name is required
            .rejects(TUPLE)                // arity 1
            .rejects(SET, SET)             // Set does not convert to Numeric or String
            // two Strings against the probe's one-hierarchy Set: String count mismatch
            .rejects(SET, STRING, STRING)

            .autoEdgeCases()
            .edgeCaseMdx("index in range",           "[Geo].Members.Item(0)")
            .edgeCaseMdx("index out of range",        "[Geo].Members.Item(100)")
            .edgeCaseMdx("index negative",            "[Geo].Members.Item(-1)")
            .edgeCaseMdx("index NULL",                "[Geo].Members.Item(NULL)")
            .edgeCaseMdx("name lookup, found",        "[Geo].Members.Item(\"North\")")
            .edgeCaseMdx("name lookup, not found",    "[Geo].Members.Item(\"ZZZ\")")
            .edgeCaseMdx("tuple item in range",       "([Geo].[All Geo].[North], [Measures].[Amount]).Item(0)")
            .edgeCaseMdx("tuple item out of range",   "([Geo].[All Geo].[North], [Measures].[Amount]).Item(5)")
            .edgeCaseMdx("tuple item index NULL",     "([Geo].[All Geo].[North], [Measures].[Amount]).Item(NULL)")
            .edgeCaseMdx("member as degenerate tuple", "([Geo].[All Geo].[North]).Item(0)")
            // Level -> Set: see the class Javadoc
            .edgeCaseMdx("bare Level receiver", "[Geo].[Region].Item(0)")
            // a bare Level is the set of its members: North is the first of [Geo].[Region]
            .value("[Geo].[Region].Item(0).Name", "North")

            .value("[Geo].Members.Item(0).Name", "All Geo")
            .value("[Geo].Members.Item(1).Name", "North")
            .value("[Geo].Members.Item(\"North\").Name", "North")
            // out-of-range, not-found and NULL-index lookups return the null member: edge cases only
            .value("([Geo].[All Geo].[North], [Measures].[Amount]).Item(0).Name", "North")
            .value("([Geo].[All Geo].[North], [Measures].[Amount]).Item(1).Name", "Amount")

            .scalarDependsOn("[Geo].Members.Item(0).Name")
            .scalarDependsOn("([Geo].[All Geo].[North], [Measures].[Amount]).Item(1).Name")

            .waive(FunctionContract.Promise.RESULT_SHAPE,
                    "returns a Member or Tuple, never a Set; there is no set-context ResultStyle to honor")

            .waive(FunctionContract.Promise.SIGNATURE,
                    "<Tuple> <Set>.Item(<String>) needs one String per hierarchy of the receiver"
                            + " (SetItemStringResolver: args.length - 1 != arity). The signature probe"
                            + " passes one String to a Tuple stub of arity 2, which is rightly refused;"
                            + " the signature text cannot say 'as many Strings as hierarchies'")


            .build();
}
