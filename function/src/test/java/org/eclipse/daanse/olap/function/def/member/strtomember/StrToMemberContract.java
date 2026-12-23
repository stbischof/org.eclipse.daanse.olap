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
package org.eclipse.daanse.olap.function.def.member.strtomember;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.SYMBOL;
import static org.eclipse.daanse.olap.api.DataType.TUPLE;
import static org.eclipse.daanse.olap.api.DataType.VALUE;

/**
 * {@code StrToMember(<String>)} returns the member that a unique-name string identifies.
 *
 * <p>The string is parsed by {@code NamesFromText.parseMember}. A name that matches no member throws
 * {@code MdxChildObjectNotFoundException}; a {@code NULL} string throws a
 * {@code DaanseEvaluationException}. Both are diagnosed errors and appear as edge cases, not
 * as value cases.
 */
public final class StrToMemberContract {

    private StrToMemberContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("StrToMember")
            .signatures("<Member> StrToMember(<String>, <Symbol>)")
            .returns(MEMBER)
            .arity(1, 2)
            .reservedWords("CONSTRAINED")

            .resolvesTo(StrToMemberFunDef.class, STRING)
            .resolvesTo(StrToMemberFunDef.class, STRING, SYMBOL)       // SSAS: StrToMember(text, CONSTRAINED)
            .resolvesWithCost(2, StrToMemberFunDef.class, VALUE)    // Value -> String
            .resolvesWithCost(4, StrToMemberFunDef.class, MEMBER)   // Member -> String
            .resolvesWithCost(4, StrToMemberFunDef.class, TUPLE)    // Tuple -> String
            .rejects(NUMERIC)          // Numeric converts to Value/Logical/Integer, never String
            .rejects(SET)               // Set does not convert to String
            .rejects()                  // arity 0
            .rejects(STRING, STRING)    // the second argument is the CONSTRAINED symbol only
            .rejects(STRING, SYMBOL, SYMBOL) // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("valid unique name",   "StrToMember(\"[Geo].[All Geo].[North]\")")
            // throws MdxChildObjectNotFoundException
            .edgeCaseMdx("unresolvable name (diagnosed exception)",
                    "StrToMember(\"[Geo].[NoSuchMember]\")")
            // throws DaanseEvaluationException
            .edgeCaseMdx("String NULL (diagnosed exception)", "StrToMember(NULL)")
            .edgeCaseMdx("empty string (diagnosed exception)", "StrToMember(\"\")")

            .value("(StrToMember(\"[Geo].[All Geo].[North]\") IS [Geo].[All Geo].[North])", "true")

            .dependsOn("StrToMember(\"[Geo].[All Geo].[North]\")")

            .scalarResultStyle("(StrToMember(\"[Geo].[All Geo].[North]\") IS [Geo].[All Geo].[North])")

            .build();
}
