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
package org.eclipse.daanse.olap.function.def.string;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;
import static org.eclipse.daanse.olap.api.DataType.VALUE;

/**
 * The contract of the MDX function {@code UCase(<String>)}: the string in upper case. One
 * overload over a single {@code STRING} parameter.
 *
 * <p>{@code UCaseFunDef.compileCall} rejects a literal {@code NULL} argument with an {@code
 * OlapRuntimeException}. Any other expression that evaluates to {@code null} at run time gives
 * {@code null}.
 */
public final class UCaseContract {

    private UCaseContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("UCase")
            .signatures("<String> UCase(<String>)")
            .returns(STRING)
            .arity(1, 1)

            .resolvesTo(UCaseFunDef.class, STRING)
            .resolvesWithCost(2, UCaseFunDef.class, VALUE)    // Value -> String
            .resolvesWithCost(4, UCaseFunDef.class, MEMBER)   // Member -> String
            .resolvesWithCost(4, UCaseFunDef.class, TUPLE)    // Tuple -> String
            .rejects(NUMERIC)          // Numeric converts to Value/Logical/Integer, never String
            .rejects(SET)               // Set converts to nothing (convertFromSet always false)
            .rejects()                  // arity 0
            .rejects(STRING, STRING)    // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("empty string",      "UCase(\"\")")
            .edgeCaseMdx("whitespace only",    "UCase(\"   \")")
            .edgeCaseMdx("special characters", "UCase(\"[a]b&c\")")
            .edgeCaseMdx("NULL literal is rejected at compile time", "UCase(NULL)")

            .value("UCase(\"abc\")",    "ABC")
            .value("UCase(\"\")",       "")
            .value("UCase(\"   \")",    "   ")
            .value("UCase(\"[a]b&c\")", "[A]B&C")

            .scalarDependsOn("UCase(\"abc\")")                                        // depends on nothing
            // a fixed member depends on every hierarchy except its own
            .scalarDoesNotDependOn("UCase([Measures].[Amount])", "[Measures]")

            .scalarResultStyle("UCase(\"abc\")")

            .build();
}
