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
package org.eclipse.daanse.olap.function.def.vba.str;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;
import static org.eclipse.daanse.olap.api.DataType.VALUE;

/**
 * The contract of the VBA-compatible MDX function {@code Str(<Value>)}: the string form of a number, without the
 * blank VBA writes before a non-negative number -- Analysis Services writes none.
 *
 * <p>The argument is compiled untyped. At evaluation a value that is not a {@code Number} throws an {@code
 * InvalidArgumentException}: {@code null}, a string, and also a member, which is not read as a cell, so {@code
 * Str([Measures].[Amount])} fails.
 *
 * <p>A whole number is written without a decimal point: {@code Str(5)} is {@code "5"}.
 */
public final class StrContract {

    private StrContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Str")
            .signatures("<String> Str(<Value>)")
            .returns(STRING)
            .arity(1, 1)

            .resolvesTo(StrFunDef.class, VALUE)
            .resolvesTo(StrFunDef.class, NUMERIC)   // Numeric -> Value, free
            .resolvesTo(StrFunDef.class, STRING)    // String -> Value, free
            .resolvesTo(StrFunDef.class, INTEGER)   // Integer -> Value, free
            .resolvesWithCost(4, StrFunDef.class, MEMBER)   // Member -> Value
            .resolvesWithCost(4, StrFunDef.class, TUPLE)    // Tuple -> Value
            .rejects(SET)          // Set converts to nothing (convertFromSet always false)
            .rejects(LEVEL)         // Level does not convert to Value
            .rejects()              // arity 0
            .rejects(NUMERIC, NUMERIC)   // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("positive number", "Str(5)")
            .edgeCaseMdx("negative number", "Str(-5)")
            .edgeCaseMdx("zero",            "Str(0)")
            .edgeCaseMdx("fractional",      "Str(0.5)")
            // a string resolves as Value, but evaluation throws InvalidArgumentException
            .edgeCaseMdx("string operand is rejected", "Str(\"abc\")")
            .edgeCaseMdx("NULL is rejected",      "Str(NULL)")

            // a whole number without a decimal point, no blank before a non-negative one
            .value("Str(5)",   "5")
            .value("Str(-5)",  "-5")
            .value("Str(0)",   "0")
            .value("Str(0.5)", "0.5")

            .scalarDependsOn("Str(5)")                                        // depends on nothing
            // the argument is a scalar: the measure's value is read, which depends on every hierarchy of the cube but
            // the measures
            .scalarDependsOn("Str([Measures].[Amount])", "[Geo].[Geo]", "[Sparse].[Sparse]", "[Time].[Time]")

            .scalarResultStyle("Str(5)")

            .build();
}
