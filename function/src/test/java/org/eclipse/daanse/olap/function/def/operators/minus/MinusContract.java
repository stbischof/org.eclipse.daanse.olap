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
package org.eclipse.daanse.olap.function.def.operators.minus;

import org.eclipse.daanse.olap.function.def.except.ExceptFunDef;
import org.eclipse.daanse.olap.testkit.function.FunctionContract;
import org.eclipse.daanse.olap.testkit.function.FunctionContract.Promise;
import static org.eclipse.daanse.olap.api.DataType.DATE_TIME;
import static org.eclipse.daanse.olap.api.DataType.INTEGER;
import static org.eclipse.daanse.olap.api.DataType.MEMBER;
import static org.eclipse.daanse.olap.api.DataType.NUMERIC;
import static org.eclipse.daanse.olap.api.DataType.SET;
import static org.eclipse.daanse.olap.api.DataType.STRING;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.olap.function.def.operators.datetime.DateArithmeticFunDef;

/**
 * {@code <Numeric Expression> - <Numeric Expression>} subtracts the right operand from the left.
 *
 * <p>Unary negation is a separate prefix operator with its own contract. A member operand is
 * read for its value, so it depends on every hierarchy except its own.
 */
public final class MinusContract {

    private MinusContract() {
    }

    public static final FunctionContract CONTRACT = FunctionContract.of("-")
            .atom(InfixOperationAtom.class)
            // no returns(...): the functions return NUMERIC, SET and DATE_TIME
            .signatures("<Numeric Expression> - <Numeric Expression>", "<Set> - <Set>",
                    "<DateTime> - <Numeric Expression>", "<DateTime> - <DateTime>")
            .arity(2, 2)

            .resolvesTo(MinusOperatorDef.class, NUMERIC, NUMERIC)
            // two sets: the first without what the second holds, as Analysis Services reads {A, B, C} - {A}
            .resolvesTo(ExceptFunDef.class, SET, SET)
            // a date: that many days earlier, or the days between two dates, as Analysis Services reckons
            .resolvesTo(DateArithmeticFunDef.class, DATE_TIME, NUMERIC)
            .resolvesTo(DateArithmeticFunDef.class, DATE_TIME, DATE_TIME)
            .resolvesTo(MinusOperatorDef.class, INTEGER, NUMERIC)          // Integer -> Numeric, free
            .resolvesWithCost(3, MinusOperatorDef.class, MEMBER, NUMERIC)  // Member -> Numeric, cost 3
            .rejects(STRING, NUMERIC)
            .rejects(SET, NUMERIC)
            .rejects()                          // arity 0
            .rejects(NUMERIC, NUMERIC, NUMERIC)  // arity 3

            .autoEdgeCases()
            .edgeCaseMdx("zero",              "0 - 5")
            .edgeCaseMdx("negative operand",   "-1 - 0")
            .edgeCaseMdx("fractional operand", "0.5 - 0")
            .edgeCaseMdx("negative result",    "3 - 10")
            .edgeCaseMdx("null left operand",  "NULL - 5")
            .edgeCaseMdx("null right operand", "5 - NULL")
            .edgeCaseMdx("largest double",     "1.7976931348623157E308 - -1.7976931348623157E308")
            .edgeCaseMdx("1E308 operand",      "1E308 - 0")
            .edgeCaseMdx("member operand",     "[Measures].[Amount] - 1")

            .value("5 - 3",   "2")
            .value("0 - 5",   "-5")
            .value("3 - 10",  "-7")
            .value("-1 - 0",  "-1")
            // a NULL operand counts as 0; only NULL - NULL is NULL
            .value("NULL - 5",  "-5")
            .value("5 - NULL",  "5")
            // dates: 5 March less 1 March is 4 days, a day back is the
            // 4th, half a day back is noon of the 4th
            .value("CDate(\"2024-03-05\") - CDate(\"2024-03-01\")", "4")
            .value("Day(CDate(\"2024-03-05\") - 1)", "4")
            .value("Hour(CDate(\"2024-03-05\") - 0.5)", "12")

            .scalarDependsOn("5 - 3")
            .scalarDoesNotDependOn("[Measures].[Amount] - 1", "[Measures]")

            .scalarResultStyle("5 - 3")
            .waive(Promise.SIGNATURE,
                    "unrelated FunDefs share the atom with different return categories, as for *: Except for two "
                            + "sets (MinusSetResolver), the date forms (MinusDateResolver) and Minus for numbers. The "
                            + "generic accepted-calls probe expands \"<Set> - <Set>\" to every category that converts "
                            + "to a set (Level, Member, Tuple), while MinusSetResolver resolves only two sets, so that "
                            + "a member minus a member stays a number; MinusDateResolver likewise only a real date.")
            .build();
}
