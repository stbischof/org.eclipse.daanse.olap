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
package org.eclipse.daanse.olap.function.def.parameter;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * {@code Parameter(<Name>, <Type>, <DefaultValue>[, <Description>])} declares a query parameter.
 * {@code Type} is the symbol {@code NUMERIC} or {@code STRING}, or a dimension, hierarchy or
 * level with a member or set default. The eight overloads have no common return category, so
 * none is declared.
 *
 * <p>{@code ParameterResolver.createFunDef} declines the match when the name is not a string
 * literal or a symbol type is not a literal. It throws when a symbol type is neither
 * {@code NUMERIC} nor {@code STRING}, when a dimension, hierarchy or level type is not constant
 * ({@code ParameterFunDef.isConstant}), when a member or set default belongs to another
 * dimension, hierarchy or level than the type, or when the description is not a string literal.
 * Only parsed MDX satisfies these preconditions, a typed stub does not, so RESOLUTION, SIGNATURE
 * and EDGE are waived.
 *
 * <p>RESULT, DEPENDENCIES and RESULT_SHAPE are waived: a {@code Parameter} call is rewritten
 * into a query parameter during validation and {@code compileCall} always throws.
 */
public final class ParameterContract {

    private static final String STUB_CANNOT_SATISFY_PRECONDITIONS =
            "ParameterResolver.createFunDef declines a call whose name is not a string literal or "
                    + "whose NUMERIC/STRING type is not a symbol literal, and throws for a dimension, "
                    + "hierarchy or level type unless ParameterFunDef.isConstant(args[1]) holds. Only "
                    + "parsed MDX produces such expressions; the typed stubs used for probing never "
                    + "do, so the resolver resolves no probed call.";

    private ParameterContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Parameter")
            .signatures(
                    "<String> Parameter(<String>, <Symbol>, <String>, <String>)",
                    "<String> Parameter(<String>, <Symbol>, <String>)",
                    "<Numeric Expression> Parameter(<String>, <Symbol>, <Numeric Expression>, <String>)",
                    "<Numeric Expression> Parameter(<String>, <Symbol>, <Numeric Expression>)",
                    "<Member> Parameter(<String>, <Hierarchy>, <Member>, <String>)",
                    "<Member> Parameter(<String>, <Hierarchy>, <Member>)",
                    "<Set> Parameter(<String>, <Hierarchy>, <Set>, <String>)",
                    "<Set> Parameter(<String>, <Hierarchy>, <Set>)")
            .arity(3, 4)

            .waive(Promise.RESOLUTION, STUB_CANNOT_SATISFY_PRECONDITIONS)
            .waive(Promise.SIGNATURE, STUB_CANNOT_SATISFY_PRECONDITIONS
                    + " The declared signature is correct; the promise is waived because its "
                    + "accepted-calls check needs resolving stubs.")
            .waive(Promise.EDGE, STUB_CANNOT_SATISFY_PRECONDITIONS
                    + " Past these two guards createFunDef still throws for a non-constant type, an "
                    + "inconsistent default value or a non-literal description, so the stub sweep of "
                    + "the edge cases cannot run without exceptions.")

            .waive(Promise.RESULT,
                    "ParameterFunDef.compileCall always throws UnsupportedOperationException: "
                            + "validation rewrites a Parameter call into a query parameter, so the call "
                            + "is never compiled.")
            .waive(Promise.DEPENDENCIES,
                    "same reasoning as Promise.RESULT above: no compiled Calc, no fixture parameter.")
            .waive(Promise.RESULT_SHAPE,
                    "same reasoning as Promise.RESULT above: no compiled Calc, no fixture parameter.")

            .build();
}
