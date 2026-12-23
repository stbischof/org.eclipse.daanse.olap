/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.as;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.calc.ResultStyle.ITERABLE;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * {@code <Set> AS <Alias>} names a set expression so that the rest of the query can refer to it.
 *
 * <p>{@code AsAliasResolver.resolve} casts {@code args[1]} to {@code NamedSetExpression} without
 * a type or bounds check. Only the parser can satisfy that precondition; a probe with type stubs
 * throws instead of resolving to empty, so the resolution, signature and edge promises are waived.
 *
 * <p>Known defect: the alias never comes into scope, so no expression that uses it validates.
 */
public final class AsContract {

    private AsContract() {
    }

    private static final String RESOLVER_NEEDS_A_REAL_NAMED_SET_EXPRESSION =
            "AsAliasResolver.resolve casts args[1] to NamedSetExpression unconditionally (and reads "
                    + "args[0]/args[1] with no bounds check). Only the parser can satisfy that precondition. "
                    + "Generic stub-based probing throws ArrayIndexOutOfBoundsException or ClassCastException "
                    + "instead of returning Optional.empty().";

    public static final FunctionContract CONTRACT = FunctionContract.of("AS")
            .atom(InfixOperationAtom.class)
            .signatures("<Set> AS <String>")
            .returns(SET)
            .arity(2, 2)

            .waive(Promise.RESOLUTION, RESOLVER_NEEDS_A_REAL_NAMED_SET_EXPRESSION)
            .waive(Promise.SIGNATURE, RESOLVER_NEEDS_A_REAL_NAMED_SET_EXPRESSION
                    + " hasDeclaredSignature() itself would pass; it is waived only because "
                    + "declaredSignatureMatchesAcceptedCalls() shares this promise and cannot run.")
            .waive(Promise.EDGE, RESOLVER_NEEDS_A_REAL_NAMED_SET_EXPRESSION)

            // an aliased set keeps its members; an aliased member becomes a one-member set
            .value("Count([Geo].Members as t)", "8")
            .value("SetToStr([Geo].[All Geo].[North] as t)", "{[Geo].[Geo].[North]}")

            // the alias adds no dependency of its own
            .dependsOn("[Geo].Members as t")

            // AsAliasCalc is an iterator calc, so the only style is ITERABLE
            .resultStyle("[Geo].Members as t", ITERABLE, ITERABLE)
            .build();
}
