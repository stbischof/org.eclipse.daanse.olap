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
package org.eclipse.daanse.olap.function.def.operators.or;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;

public class OrStringOperatorDef extends AbstractFunctionDefinition {

    // <String Expression> || <String Expression>
    static InfixOperationAtom infixOperationAtom = new InfixOperationAtom("||");
    static FunctionMetaData functionMetaData = new FunctionMetaDataR(infixOperationAtom, "Concatenates two strings.",
            DataType.STRING, new FunctionParameterR[] { FunctionParameterR.param(DataType.VALUE, "String1").describedAs("First String Expression"),
                    FunctionParameterR.param(DataType.VALUE, "String2").describedAs("Second String Expression")}).withTextKey("Or.String.Operator").caption("OR Operation");

    public OrStringOperatorDef() {
        super(functionMetaData);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        // any scalar: a number or a name goes in as its text
        final Calc<?> calc0 = compiler.compileExactScalar(call.getArg(0));
        final Calc<?> calc1 = compiler.compileExactScalar(call.getArg(1));
        return new OrStringCalc(call.getType(), calc0, calc1);
    }

}
