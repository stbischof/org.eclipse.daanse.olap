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
package org.eclipse.daanse.olap.function.def.nonstandard;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;
import static org.eclipse.daanse.olap.api.calc.ResultStyle.ITERABLE;
import static org.eclipse.daanse.olap.api.calc.ResultStyle.MUTABLE_LIST;

/**
 * {@code CachedExists(<Set>, <Tuple>, <String>)} is a non-standard function that filters a set
 * to the tuples whose ancestors at the depth of the subtotal tuple equal that subtotal, like
 * {@code Exists(<Set>, <Tuple>)}.
 *
 * <p>The partition of the set is kept in a query-scoped cache keyed by the {@code String} name
 * and the levels of the subtotal's members, so calls for different subtotals at the same levels
 * build it once.
 * A subtotal at the {@code All} member keeps the whole set, because every member climbs to it.
 * The call depends on whatever its arguments depend on.
 * Known defect: the calc hands out its own list instead of a copy.
 */
public final class CachedExistsContract {

    private CachedExistsContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("CachedExists")
            .signatures("<Set> CachedExists(<Set>, <Tuple>, <String>)")
            .returns(SET)
            .arity(3, 3)

            .resolvesTo(CachedExistsFunDef.class, SET, TUPLE, STRING)
            .resolvesWithCost(1, CachedExistsFunDef.class, LEVEL, TUPLE, STRING)    // Level -> Set
            .resolvesWithCost(2, CachedExistsFunDef.class, MEMBER, TUPLE, STRING)   // Member -> Set
            .resolvesWithCost(2, CachedExistsFunDef.class, TUPLE, TUPLE, STRING)    // Tuple -> Set
            .rejects(DIMENSION, TUPLE, STRING)   // Dimension does not convert to Set
            .rejects(HIERARCHY, TUPLE, STRING)   // Hierarchy does not convert to Set
            .rejects(NUMERIC, TUPLE, STRING)
            .rejects(STRING, TUPLE, STRING)

            .resolvesWithCost(1, CachedExistsFunDef.class, SET, MEMBER, STRING)     // Member -> Tuple
            .resolvesWithCost(1, CachedExistsFunDef.class, SET, HIERARCHY, STRING)  // Hierarchy -> Tuple
            .resolvesWithCost(2, CachedExistsFunDef.class, SET, DIMENSION, STRING)  // Dimension -> Tuple
            .rejects(SET, LEVEL, STRING)    // Level does not convert to Tuple
            .rejects(SET, SET, STRING)

            .resolvesWithCost(4, CachedExistsFunDef.class, SET, TUPLE, MEMBER)      // Member -> String
            .rejects(SET, TUPLE, NUMERIC)   // Numeric does not convert to String
            .rejects(SET, TUPLE, SET)

            .rejects()                              // arity 0
            .rejects(SET, TUPLE, STRING, STRING)    // arity 4

            .autoEdgeCases()
            .edgeCaseMdx("subtotal at the Region level", "CachedExists([Geo].Members, ([Geo].[All Geo].[North]), \"a\")")
            .edgeCaseMdx("subtotal rolled up to the All member",
                    "CachedExists([Geo].Members, ([Geo].DefaultMember), \"b\")")
            .edgeCaseMdx("member as subtotal",
                    "CachedExists([Geo].Members, [Geo].[All Geo].[South], \"c\")")

            // a region subtotal keeps that region and its descendants; the All member
            // ([Geo].DefaultMember) is every member's ancestor, so the whole set survives
            .value("SetToStr(CachedExists([Geo].Members, ([Geo].[All Geo].[North]), \"a\"))", "{[Geo].[Geo].[North], [Geo].[Geo].[North].[A], "
                            + "[Geo].[Geo].[North].[B]}")
            // another name: a separate partition, although same-level subtotals could share one
            .value("SetToStr(CachedExists([Geo].Members, ([Geo].[All Geo].[South]), \"a2\"))", "{[Geo].[Geo].[South], [Geo].[Geo].[South].[C], "
                            + "[Geo].[Geo].[South].[D], [Geo].[Geo].[South].[E]}")
            .value("SetToStr(CachedExists([Geo].Members, ([Geo].DefaultMember), \"b\"))",
                    "{[Geo].[Geo].[All Geo], [Geo].[Geo].[North], "
                            + "[Geo].[Geo].[North].[A], [Geo].[Geo].[North].[B], "
                            + "[Geo].[Geo].[South], [Geo].[Geo].[South].[C], "
                            + "[Geo].[Geo].[South].[D], [Geo].[Geo].[South].[E]}")

            .dependsOn("CachedExists([Geo].Members, ([Geo].[All Geo].[North]), \"a\")")

            .resultStyle("CachedExists([Geo].Members, ([Geo].[All Geo].[North]), \"a\")", MUTABLE_LIST, MUTABLE_LIST)
            .resultStyle("CachedExists([Geo].Members, ([Geo].[All Geo].[North]), \"a\")", ITERABLE, MUTABLE_LIST)
            .independentMutableList("CachedExists([Geo].Members, ([Geo].[All Geo].[North]), \"a\")")

            .build();
}
