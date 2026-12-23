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
package org.eclipse.daanse.olap.function.def.crossjoin;

import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.function.def.operators.multiply.MultiplyOperatorDef;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;

/**
 * The operator {@code *} is {@code <Set> * <Set>} (cross join) or
 * {@code <Numeric Expression> * <Numeric Expression>} (multiplication).
 *
 * <p>Two functions share the atom: {@code CrossJoinFunDef} and {@code MultiplyOperatorDef}.
 * {@code StarCrossJoinResolver} resolves to empty in a scalar position
 * ({@code Validator.requiresExpression()}), so the calling context decides which one wins.
 */
public final class StarContract {

    private StarContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("*")
            .atom(InfixOperationAtom.class)
            // no returns(...): the two functions return SET and NUMERIC
            .signatures("<Set> * <Set>", "<Numeric Expression> * <Numeric Expression>")
            .arity(2, Integer.MAX_VALUE)   // as declared; only two arguments resolve, see below

            // set context: CrossJoin when an operand is a set (SSAS); two members multiply as everywhere else,
            // their cells converted to numbers (Mondrian crossed them)
            .resolvesTo(CrossJoinFunDef.class, SET, SET)
            .resolvesTo(CrossJoinFunDef.class, SET, MEMBER)
            .resolvesTo(CrossJoinFunDef.class, MEMBER, SET)
            .resolvesWithCost(6, MultiplyOperatorDef.class, MEMBER, MEMBER)   // Member -> Numeric, twice
            .resolvesTo(MultiplyOperatorDef.class, NUMERIC, NUMERIC)
            .resolvesTo(MultiplyOperatorDef.class, INTEGER, NUMERIC)
            .resolvesWithCost(3, MultiplyOperatorDef.class, MEMBER, NUMERIC)   // Member -> Numeric
            // scalar context: StarCrossJoinResolver resolves to empty, so Multiply wins
            .resolvesToInScalarContext(MultiplyOperatorDef.class, MEMBER, MEMBER)
            .resolvesToInScalarContext(MultiplyOperatorDef.class, NUMERIC, NUMERIC)
            .rejects(STRING, NUMERIC)
            .rejects()
            // the declared "Set1, Set2, ..." overload is not honoured: only the three
            // two-argument FunDefs resolve
            .rejects(SET, SET, SET)

            // an edge case runs as a calculated member, in scalar context: Multiply only
            .autoEdgeCases()
            .edgeCaseMdx("zero",              "0 * 5")
            .edgeCaseMdx("negative",          "-3 * 4")
            .edgeCaseMdx("operand -1",        "-1 * 5")
            .edgeCaseMdx("fractional operand", "0.5 * 2")
            .edgeCaseMdx("null operand",      "NULL * 5")
            .edgeCaseMdx("largest double",    "1.7976931348623157E308 * 2")
            .edgeCaseMdx("1E308 operand",     "1E308 * 2")
            .edgeCaseMdx("member operand",    "[Measures].[Amount] * 1")

            .value("2 * 3",   "6")
            .value("0 * 5",   "0")
            .value("-3 * 4",  "-12")
            .value("0.5 * 2", "1")
            .valueIsNull("NULL * 5")

            // Multiply, scalar context
            .scalarDependsOn("2 * 3")                                              // depends on nothing
            .scalarDoesNotDependOn("[Measures].[Amount] * 2", "[Measures]")
            // CrossJoin, set context
            .dependsOn("[Geo].Members * [Measures].[Amount]")

            // CrossJoin only: Multiply returns a scalar and has no set shape
            .resultStyle("[Geo].Members * [Measures].[Amount]",
                         ResultStyle.MUTABLE_LIST, ResultStyle.MUTABLE_LIST)
            .resultStyle("[Geo].Members * [Measures].[Amount]",
                         ResultStyle.ITERABLE, ResultStyle.ITERABLE)
            .independentMutableList("[Geo].Members * [Measures].[Amount]")

            .waive(Promise.SIGNATURE,
                    "two unrelated FunDefs share one atom with different return categories. The generic "
                            + "accepted-calls probe (declaredSignatureMatchesAcceptedCalls) reports dozens of "
                            + "resolver-only matches beyond that: Multiply's two <Numeric Expression> "
                            + "parameters accept every category TypeUtil.canConvert can coerce to NUMERIC "
                            + "(Member, Tuple, Value, Null, Integer), none of "
                            + "which the declared \"<Numeric Expression> * <Numeric Expression>\" signature "
                            + "spells out. The same is true of every simple numeric-parameter function, "
                            + "it is just far more visible here because both parameters are numeric. "
                            + "StarCrossJoinResolver.getRepresentativeFunctionMetaDatas() additionally "
                            + "advertises a repeatable Set/Set overload that resolve() does not actually "
                            + "accept beyond two arguments, see rejects(SET, SET, SET) above.")
            .build();
}
