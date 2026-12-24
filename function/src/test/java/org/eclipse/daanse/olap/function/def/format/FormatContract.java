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
package org.eclipse.daanse.olap.function.def.format;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DATE_TIME;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

/**
 * The contract of the MDX function {@code Format}: {@code Format(<Value>, <String>)} renders a Member,
 * Numeric or DateTime value through a VB-style format mask and returns a String.
 *
 * <p>A NULL mask behaves like an empty one: the format engine falls back to a locale default.
 * A literal mask compiles into a calc whose only child is the value; a computed mask is a second
 * child, so its hierarchy dependencies are reported too. A literal member value is read through a
 * wrapper that fixes the member's hierarchy and depends on every other one.
 */
public final class FormatContract {

    private FormatContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Format")
            .signatures(
                    "<String> Format(<Member>, <String>)",
                    "<String> Format(<Numeric Expression>, <String>)",
                    "<String> Format(<DateTime>, <String>)")
            .returns(STRING)
            .arity(2, 2)

            .resolvesTo(FormatFunDef.class, MEMBER, STRING)
            .resolvesTo(FormatFunDef.class, NUMERIC, STRING)
            .resolvesTo(FormatFunDef.class, DATE_TIME, STRING)
            .resolvesTo(FormatFunDef.class, INTEGER, STRING)   // Integer -> Numeric, free
            .rejects(SET, STRING)          // Set converts to none of Member/Numeric/DateTime
            .rejects(NUMERIC, NUMERIC)      // Numeric does not convert to String
            .rejects()                      // arity 0
            .rejects(NUMERIC, STRING, STRING)   // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("empty format string",                  "Format(1234, \"\")")
            .edgeCaseMdx("whitespace-only format string",        "Format(1234, \"   \")")
            .edgeCaseMdx("format string with brackets and ampersand", "Format(1234, \"[a]b&c\")")
            .edgeCaseMdx("null format string",                   "Format(1234, NULL)")
            .edgeCaseMdx("member value",                         "Format([Measures].[Amount], \"#,##0\")")
            .edgeCaseMdx("date value",                           "Format(Now(), \"yyyy\")")
            .edgeCaseMdx("variable (non-literal) format string", "Format(1234, [Geo].CurrentMember.Name)")

            // thousands grouping and fixed decimal padding
            .value("Format(1234, \"#,##0\")", "1,234")
            .value("Format(3, \"0.00\")", "3.00")
            // a member value formats its current cell value
            .value("Format([Measures].[Amount], \"#,##0\")", "150")

            .scalarDoesNotDependOn("Format([Measures].[Amount], \"#,##0\")", "[Measures]")
            .scalarDependsOn("Format(1234, [Geo].CurrentMember.Name)", "[Geo].[Geo]")

            .scalarResultStyle("Format(1234, \"#,##0\")")
            .build();
}
