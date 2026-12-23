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
package org.eclipse.daanse.olap.function.def.operators.plus;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;

/** {@code <String> + <String>}: SSAS joins two texts with +. */
public class PlusStringOperatorDef extends AbstractFunctionDefinition {

    static InfixOperationAtom infixOperationAtom = new InfixOperationAtom("+");
    static FunctionMetaData functionMetaData = new FunctionMetaDataR(infixOperationAtom, "Concatenates two strings.",
            DataType.STRING, new FunctionParameterR[] {
                    FunctionParameterR.param(DataType.STRING, "String1").describedAs("First String Expression"),
                    FunctionParameterR.param(DataType.STRING, "String2").describedAs("Second String Expression") })
            .withTextKey("Plus.String.Operator").caption("Plus Operation");

    public PlusStringOperatorDef() {
        super(functionMetaData);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        final StringCalc calc0 = compiler.compileString(call.getArg(0));
        final StringCalc calc1 = compiler.compileString(call.getArg(1));
        return new PlusStringCalc(call.getType(), calc0, calc1);
    }
}
