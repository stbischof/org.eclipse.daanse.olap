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
package org.eclipse.daanse.olap.function.def.operators.datetime;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;

/** One of the four forms + and - take between a date and a number of days or between two dates. */
public class DateArithmeticFunDef extends AbstractFunctionDefinition {

    enum Form {
        /** {@code <DateTime> + <Numeric>} */
        DATE_PLUS_DAYS,
        /** {@code <Numeric> + <DateTime>} */
        DAYS_PLUS_DATE,
        /** {@code <DateTime> - <Numeric>} */
        DATE_MINUS_DAYS,
        /** {@code <DateTime> - <DateTime>} */
        DATE_MINUS_DATE
    }

    private final Form form;

    DateArithmeticFunDef(FunctionMetaData functionMetaData, Form form) {
        super(functionMetaData);
        this.form = form;
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        return switch (form) {
        case DATE_PLUS_DAYS -> new DatePlusDaysCalc(call.getType(), compiler.compileDateTime(call.getArg(0)),
                compiler.compileDouble(call.getArg(1)), 1);
        case DAYS_PLUS_DATE -> new DatePlusDaysCalc(call.getType(), compiler.compileDateTime(call.getArg(1)),
                compiler.compileDouble(call.getArg(0)), 1);
        case DATE_MINUS_DAYS -> new DatePlusDaysCalc(call.getType(), compiler.compileDateTime(call.getArg(0)),
                compiler.compileDouble(call.getArg(1)), -1);
        case DATE_MINUS_DATE -> new DaysBetweenCalc(call.getType(), compiler.compileDateTime(call.getArg(0)),
                compiler.compileDateTime(call.getArg(1)));
        };
    }
}
