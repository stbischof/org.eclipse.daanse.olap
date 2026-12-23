/*
 * Copyright (c) 2024 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.vba.weekdayname;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.DecimalType;
import org.eclipse.daanse.olap.calc.base.constant.ConstantBooleanCalc;
import org.eclipse.daanse.olap.calc.base.constant.ConstantIntegerCalc;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;

/** WeekdayName(weekday[, abbreviate[, firstDayOfWeek]]): the two optional arguments as in VBA. */
public class WeekdayNameFunDef  extends AbstractFunctionDefinition {

    static FunctionOperationAtom atom = new FunctionOperationAtom("WeekdayName");
    static String description = """
        Returns a string indicating the specified day of the week.""";
    static FunctionMetaData functionMetaData = new FunctionMetaDataR(atom, description,
            DataType.STRING, new FunctionParameterR[] {
                    FunctionParameterR.param(DataType.INTEGER, "Weekday").describedAs("Weekday"),
                    FunctionParameterR.param(DataType.LOGICAL, "abbreviate").describedAs("Abbreviate").asOptional(),
                    FunctionParameterR.param(DataType.INTEGER, "First_day_of_week").describedAs("First day of week").asOptional() })
            .withTextKey("WeekdayName").caption("WeekdayName Function");

    public WeekdayNameFunDef() {
        super(functionMetaData);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        final IntegerCalc weekdayCalc = compiler.compileInteger(call.getArg(0));
        final BooleanCalc abbreviateCalc = call.getArgCount() > 1 ? compiler.compileBoolean(call.getArg(1))
                : new ConstantBooleanCalc(BooleanType.INSTANCE, false);
        final IntegerCalc firstDayOfWeekCalc = call.getArgCount() > 2 ? compiler.compileInteger(call.getArg(2))
                : new ConstantIntegerCalc(new DecimalType(Integer.MAX_VALUE, 0), 1);
        return new WeekdayNameCalc(call.getType(), weekdayCalc, abbreviateCalc, firstDayOfWeekCalc);
    }
}
