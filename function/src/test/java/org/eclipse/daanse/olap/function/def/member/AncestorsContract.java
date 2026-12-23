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
package org.eclipse.daanse.olap.function.def.member;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.DIMENSION;
import static org.eclipse.daanse.olap.api.DataType.HIERARCHY;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.LEVEL;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.olap.api.calc.ResultStyle;

/**
 * {@code Ancestors(<Member>, <Level>|<Numeric Expression>)} returns the set of the one ancestor of a member on
 * a level or at a distance, as SSAS answers it.
 *
 * <p>Both overloads compile to {@code AncestorsFunDef}, which picks the form from the type of the second
 * argument. A distance of {@code NULL}, zero or less gives the empty set.
 *
 * <p>Known defect: the MDX parser treats {@code Ancestors} as a reserved token and cannot read these
 * expressions. Every value, dependency and result-style case is marked as a known defect. The edge cases pass
 * without reaching the function: as the formula of a calculated member the unreadable text is taken as a
 * string literal.
 */
public final class AncestorsContract {

    private static final String PARSED_AS_STRING_LITERAL =
            "the MDX parser cannot read this expression. A calculated member whose formula cannot be"
                    + " parsed is taken as a string literal (MdxParserUtil.getExpression in"
                    + " org.eclipse.daanse.mdx catches the parse failure), so the cell holds the text of"
                    + " the formula and the function is never called";

    private static final String PARSER_REJECTS =
            "the MDX parser rejects this expression outright: Ancestors is a reserved token that its"
                    + " grammar does not accept here, so the query never reaches the function. The defect"
                    + " is in org.eclipse.daanse.mdx, not in this module";

    private AncestorsContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("Ancestors")
            .signatures(
                    "<Set> Ancestors(<Member>, <Level>)",
                    "<Set> Ancestors(<Member>, <Numeric Expression>)")
            .returns(SET)
            .arity(2, 2)

            .resolvesTo(AncestorsFunDef.class, MEMBER, LEVEL)
            .resolvesTo(AncestorsFunDef.class, MEMBER, NUMERIC)
            .resolvesTo(AncestorsFunDef.class, MEMBER, INTEGER)   // Integer -> Numeric, free
            .resolvesWithCost(1, AncestorsFunDef.class, HIERARCHY, LEVEL)    // Hierarchy -> Member
            .resolvesWithCost(2, AncestorsFunDef.class, DIMENSION, LEVEL)    // Dimension -> Member
            .rejects(SET, LEVEL)       // Set does not convert to Member
            .rejects(MEMBER, SET)       // Set converts to neither Level nor Numeric
            .rejects(MEMBER, STRING)    // String does not convert to Level or Numeric
            .rejects()                  // arity 0
            .rejects(MEMBER)             // arity 1
            .rejects(MEMBER, LEVEL, LEVEL)   // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("level form",
                    "Ancestors([Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent.Level)")
            .edgeCaseMdx("distance 1",        "Ancestors([Geo].[All Geo].[North], 1)")
            .edgeCaseMdx("distance 0",        "Ancestors([Geo].[All Geo].[North], 0)")
            .edgeCaseMdx("distance negative", "Ancestors([Geo].[All Geo].[North], -1)")
            .edgeCaseMdx("distance NULL",     "Ancestors([Geo].[All Geo].[North], NULL)")

            // North sits directly below All, so it has exactly one ancestor, the All member
            .value("Count(Ancestors([Geo].[All Geo].[North], 1))", "1")
            .value("Count(Ancestors([Geo].[All Geo].[North], 0))", "0")
            .value("Count(Ancestors([Geo].[All Geo].[North], [Geo].[All Geo].[North].Parent.Level))", "1")
            .value("(Ancestors([Geo].[All Geo].[North], 1).Item(0) IS [Geo].[All Geo].[North].Parent)", "true")

            .dependsOn("Ancestors([Geo].[All Geo].[North], 1)")

            .resultStyle("Ancestors([Geo].[All Geo].[North], 1)", ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            // asked for an iterable, it answers with a mutable list, which is one
            .resultStyle("Ancestors([Geo].[All Geo].[North], 1)", ResultStyle.ITERABLE, ResultStyle.MUTABLE_LIST)
            .independentMutableList("Ancestors([Geo].[All Geo].[North], 1)")

            .build();
}
