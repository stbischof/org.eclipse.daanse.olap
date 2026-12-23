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
package org.eclipse.daanse.olap.function.def.generate;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;
import static org.eclipse.daanse.olap.api.DataType.SYMBOL;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * The contract of the MDX function {@code Generate}. {@code Generate(<Set1>, <Set2>[, ALL])} unions
 * Set2 evaluated for each member of Set1; {@code Generate(<Set>, <String>[, <Separator>])} and
 * {@code Generate(<Set>, <Numeric>, <Separator>)} join one string per member.
 *
 * <p>The return category is Set or String depending on the second argument, so no single
 * {@code returns} is declared. Neither resolver declares {@code ALL} as a reserved word; it parses
 * as a symbol only because {@code Except}, {@code Intersect} and {@code Union} register it globally.
 * The quoted formula of a calculated member is parsed without the reserved words, so the
 * {@code value} case with {@code ALL} is a known defect. The first argument's hierarchy is excluded
 * from the dependencies, because the iteration itself binds it.
 */
public final class GenerateContract {

    private GenerateContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Generate")
            .signatures(
                    "<Set> Generate(<Set>, <Set>, <Symbol>)",
                    "<String> Generate(<Set>, <String>)",
                    "<String> Generate(<Set>, <String>, <String>)",
                    "<String> Generate(<Set>, <Numeric Expression>, <String>)")
            .arity(2, 3)

            .resolvesTo(GenerateFunDef.class, SET, SET)
            .resolvesTo(GenerateFunDef.class, SET, SET, SYMBOL)
            .resolvesTo(GenerateFunDef.class, SET, STRING)
            .resolvesTo(GenerateFunDef.class, SET, STRING, STRING)
            .resolvesTo(GenerateFunDef.class, SET, NUMERIC, STRING)
            .resolvesWithCost(2, GenerateFunDef.class, MEMBER, SET)      // Member -> Set
            .resolvesWithCost(2, GenerateFunDef.class, MEMBER, STRING)   // Member -> Set (arg0 only)
            .rejects(SET)                  // arity 1
            .rejects()                     // arity 0
            .rejects(SET, NUMERIC)         // the numeric form needs the Separator: arity 3, not 2
            .rejects(SET, SET, STRING)     // the Set-form's third arg must be the ALL symbol
            .rejects(SET, STRING, SET)     // the String-form's Separator must be a String
            .rejects(SET, SET, SET, SET)   // arity 4

            .autoEdgeCases()
            .edgeCaseMdx("empty outer set",              "Generate({}, [Geo].Members)")
            .edgeCaseMdx("empty inner set",               "Generate([Geo].Members, {})")
            .edgeCaseMdx("duplicates removed by default", "Generate([Geo].Members, {[Measures].[Amount]})")
            .edgeCaseMdx("ALL retains duplicates",         "Generate([Geo].Members, {[Measures].[Amount]}, ALL)")
            .edgeCaseMdx("Set2 references CurrentMember",  "Generate([Geo].Members, {[Geo].CurrentMember})")
            .edgeCaseMdx("string form, default separator", "Generate([Geo].Members, [Geo].CurrentMember.Name)")
            .edgeCaseMdx("string form, explicit separator", "Generate([Geo].Members, [Geo].CurrentMember.Name, \", \")")
            .edgeCaseMdx("numeric form",                    "Generate([Geo].Members, 1, \", \")")
            .edgeCaseMdx("string form, empty set",          "Generate({}, [Geo].CurrentMember.Name)")

            // a constant Set2 yields the same tuple per member: deduplicated by default, kept by ALL
            .value("Count(Generate([Geo].Members, {[Measures].[Amount]}))", "1")
            .value("Count(Generate([Geo].Members, {[Measures].[Amount]}, ALL))", "8")
            .value("SetToStr(Generate([Geo].Members, {[Measures].[Amount]}))", "{[Measures].[Amount]}")
            .value("Generate([Geo].Members, [Geo].CurrentMember.Name)", "All GeoNorthABSouthCDE")
            .value("Generate([Geo].Members, [Geo].CurrentMember.Name, \", \")", "All Geo, North, A, B, South, C, D, E")

            // Set1's own hierarchy is excluded; Set2 here depends on nothing outside the iteration
            .dependsOn("Generate([Geo].Members, {[Measures].[Amount]})")
            // CurrentMember of the iterated hierarchy is bound by the iteration, not by the outer context
            .dependsOn("Generate([Geo].Members, {[Geo].CurrentMember})")
            .scalarDependsOn("Generate([Geo].Members, [Geo].CurrentMember.Name)")

            // only the Set-returning overload has a result style to honour
            .resultStyle("Generate([Geo].Members, {[Measures].[Amount]})",
                         ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("Generate([Geo].Members, {[Measures].[Amount]})",
                         ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Generate([Geo].Members, {[Measures].[Amount]})")

            .build();
}
