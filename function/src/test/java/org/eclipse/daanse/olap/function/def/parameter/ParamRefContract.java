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
import static org.eclipse.daanse.olap.api.DataType.VALUE;

import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * {@code ParamRef(<String>)} returns the current value of a query parameter declared with
 * {@code Parameter(...)}.
 *
 * <p>{@code ParamRefResolver.createFunDef} declines the match unless the name is a string
 * literal, so {@code resolve()} does not throw. Only parsed MDX supplies a literal, a typed stub
 * does not, so RESOLUTION and SIGNATURE are waived while the edge cases run.
 *
 * <p>RESULT, DEPENDENCIES and RESULT_SHAPE are waived: a {@code ParamRef} call is rewritten into
 * a reference to the query parameter during validation and {@code compileCall} always throws.
 */
public final class ParamRefContract {

    private static final String STUB_CANNOT_BE_A_LITERAL =
            "ParamRefResolver.createFunDef declines a call whose name is not a string literal. "
                    + "Only parsed MDX produces a literal; the typed stubs used for probing never do, "
                    + "so the resolver declines every probed call.";

    private ParamRefContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("ParamRef")
            .signatures("<Value> ParamRef(<String>)")
            .returns(VALUE)
            .arity(1, 1)

            .waive(Promise.RESOLUTION, STUB_CANNOT_BE_A_LITERAL)
            .waive(Promise.SIGNATURE, STUB_CANNOT_BE_A_LITERAL
                    + " The declared signature is correct; the promise is waived because its "
                    + "accepted-calls check needs resolving stubs.")

            .autoEdgeCases()
            .edgeCaseMdx("simple name",       "ParamRef(\"SomeParam\")")
            .edgeCaseMdx("empty string name",  "ParamRef(\"\")")
            .edgeCaseMdx("whitespace name",    "ParamRef(\"   \")")
            .edgeCaseMdx("special characters", "ParamRef(\"[a]b&c\")")
            // the category of a NULL literal is NULL, not STRING, so this does not resolve
            .edgeCaseMdx("name NULL (does not resolve)", "ParamRef(NULL)")

            .waive(Promise.RESULT,
                    "ParameterFunDef.compileCall always throws UnsupportedOperationException: "
                            + "validation rewrites a ParamRef call into a reference to the query "
                            + "parameter, so the call is never compiled.")
            .waive(Promise.DEPENDENCIES,
                    "same reasoning as Promise.RESULT above: no compiled Calc, no fixture parameter.")
            .waive(Promise.RESULT_SHAPE,
                    "same reasoning as Promise.RESULT above: no compiled Calc, no fixture parameter.")

            .build();
}
