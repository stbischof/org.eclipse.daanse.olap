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
package org.eclipse.daanse.olap.function.def.string;

import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;
import static org.eclipse.daanse.olap.api.DataType.VALUE;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;

/**
 * The contract of the MDX function {@code UrlEscapeFragment(<String>)}: the text escaped for a part of a URL as SSAS
 * escapes it. One overload over a single {@code STRING} parameter; a NULL is
 * an error cell in SSAS's words.
 */
public final class UrlEscapeFragmentContract {

    private UrlEscapeFragmentContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("UrlEscapeFragment")
            .signatures("<String> UrlEscapeFragment(<String>)")
            .returns(STRING)
            .arity(1, 1)
            .resolvesTo(UrlEscapeFragmentFunDef.class, STRING)
            .resolvesWithCost(2, UrlEscapeFragmentFunDef.class, VALUE)    // Value -> String
            .resolvesWithCost(4, UrlEscapeFragmentFunDef.class, MEMBER)   // Member -> String
            .resolvesWithCost(4, UrlEscapeFragmentFunDef.class, TUPLE)    // Tuple -> String
            .rejects(NUMERIC)
            .rejects(SET)
            .rejects()
            .rejects(STRING, STRING)
            .autoEdgeCases()
            .edgeCaseMdx("empty string", "UrlEscapeFragment(\"\")")
            .edgeCaseMdx("NULL literal is an error cell", "UrlEscapeFragment(NULL)")
            .value("UrlEscapeFragment(\"[a] b&c\")", "%5ba%5d%20b%26c")
            .value("UrlEscapeFragment(\"\")", "")
            .value("UrlEscapeFragment(\"a-b_c.d/e~f\")", "a-b_c.d/e~f")
            .scalarDependsOn("UrlEscapeFragment(\"abc\")")
            .scalarDoesNotDependOn("UrlEscapeFragment([Measures].[Amount])", "[Measures]")
            .scalarResultStyle("UrlEscapeFragment(\"abc\")")
            .build();
}
