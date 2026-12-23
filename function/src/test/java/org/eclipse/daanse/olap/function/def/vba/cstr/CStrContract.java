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
package org.eclipse.daanse.olap.function.def.vba.cstr;

import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;
import static org.eclipse.daanse.olap.api.DataType.VALUE;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;

/**
 * {@code CStr(<Value>)} gives the value as a text, as Analysis Services writes it: a whole number without a decimal
 * point, at most 15 significant digits, a truth value as -1 or 0, a text as it is.
 */
public final class CStrContract {

    private CStrContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("CStr")
            .signatures("<String> CStr(<Value>)")
            .returns(STRING)
            .arity(1, 1)

            .resolvesTo(CStrFunDef.class, VALUE)
            .resolvesTo(CStrFunDef.class, NUMERIC)   // Numeric -> Value, free
            .resolvesTo(CStrFunDef.class, STRING)    // String -> Value, free
            .resolvesTo(CStrFunDef.class, INTEGER)   // Integer -> Value, free
            .resolvesWithCost(4, CStrFunDef.class, MEMBER)   // Member -> Value
            .resolvesWithCost(4, CStrFunDef.class, TUPLE)    // Tuple -> Value
            .rejects(SET)
            .rejects(LEVEL)
            .rejects()                    // arity 0
            .rejects(NUMERIC, NUMERIC)    // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("whole number", "CStr(2)")
            .edgeCaseMdx("fraction", "CStr(0.1 + 0.2)")
            .edgeCaseMdx("truth value", "CStr(1 = 1)")

            .value("CStr(1.5)", "1.5")
            .value("CStr(2)", "2")
            .value("CStr(-0.5)", "-0.5")
            .value("CStr(0.1 + 0.2)", "0.3")
            .value("CStr(1 = 1)", "-1")
            .value("CStr(1 = 0)", "0")
            .value("CStr(\"Jena\")", "Jena")

            .scalarDependsOn("CStr(2)")   // depends on nothing
            .scalarResultStyle("CStr(2)")

            .build();
}
