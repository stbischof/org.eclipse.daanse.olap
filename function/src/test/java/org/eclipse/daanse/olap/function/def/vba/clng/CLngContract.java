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
package org.eclipse.daanse.olap.function.def.vba.clng;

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
 * {@code CLng(<Value>)} gives the value as a whole number, a half rounding to the even neighbour, as Analysis
 * Services answers; it is CInt's calc, a VBA Long having 32 bits here.
 */
public final class CLngContract {

    private CLngContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("CLng")
            .signatures("<Integer> CLng(<Value>)")
            .returns(INTEGER)
            .arity(1, 1)

            .resolvesTo(CLngFunDef.class, VALUE)
            .resolvesTo(CLngFunDef.class, NUMERIC)   // Numeric -> Value, free
            .resolvesTo(CLngFunDef.class, STRING)    // String -> Value, free
            .resolvesTo(CLngFunDef.class, INTEGER)   // Integer -> Value, free
            .resolvesWithCost(4, CLngFunDef.class, MEMBER)   // Member -> Value
            .resolvesWithCost(4, CLngFunDef.class, TUPLE)    // Tuple -> Value
            .rejects(SET)
            .rejects(LEVEL)
            .rejects()                    // arity 0
            .rejects(NUMERIC, NUMERIC)    // arity 2

            .autoEdgeCases()
            .edgeCaseMdx("half to even", "CLng(2.5)")
            .edgeCaseMdx("negative half", "CLng(-2.5)")
            .edgeCaseMdx("text", "CLng(\"2.5\")")

            .value("CLng(2.5)", "2")
            .value("CLng(3.5)", "4")
            .value("CLng(-2.5)", "-2")
            .value("CLng(\"2.5\")", "2")   // a text is read, then rounded the same way

            .scalarDependsOn("CLng(2.5)")   // depends on nothing
            .scalarResultStyle("CLng(2.5)")

            .build();
}
