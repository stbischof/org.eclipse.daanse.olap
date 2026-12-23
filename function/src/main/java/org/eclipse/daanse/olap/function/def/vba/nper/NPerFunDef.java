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
package org.eclipse.daanse.olap.function.def.vba.nper;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;

public class NPerFunDef  extends AbstractFunctionDefinition {

    static FunctionOperationAtom atom = new FunctionOperationAtom("NPer");
    static String description = """
        Returns a Double specifying the number of periods for an annuity
        based on periodic, fixed payments and a fixed interest rate.""";
    static FunctionMetaData functionMetaData = new FunctionMetaDataR(atom, description,
            DataType.NUMERIC, new FunctionParameterR[] { 
                    FunctionParameterR.param(DataType.NUMERIC, "Rate").describedAs("Rate"),
                    FunctionParameterR.param(DataType.NUMERIC, "Pmt").describedAs("Pmt"),
                    FunctionParameterR.param(DataType.NUMERIC, "Pv").describedAs("Pv"),
                    FunctionParameterR.param(DataType.NUMERIC, "Fv").describedAs("Fv"),
                    FunctionParameterR.param(DataType.LOGICAL, "Due").describedAs("Due") }).withTextKey("NPer").caption("NPer Function");

    public NPerFunDef() {
        super(functionMetaData);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        final DoubleCalc rateCalc = compiler.compileDouble(call.getArg(0));
        final DoubleCalc pmtCalc = compiler.compileDouble(call.getArg(1));
        final DoubleCalc pvCalc = compiler.compileDouble(call.getArg(2));
        final DoubleCalc fvCalc = compiler.compileDouble(call.getArg(3));
        final BooleanCalc dueCalc = compiler.compileBoolean(call.getArg(4));
        return new NPerCalc(call.getType(), rateCalc, pmtCalc, pvCalc, fvCalc, dueCalc);
    }

}
