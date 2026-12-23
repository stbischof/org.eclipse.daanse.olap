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
package org.eclipse.daanse.olap.function.def.operators.multiply;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;

public class MultiplyOperatorDef extends AbstractFunctionDefinition {

    // <Numeric Expression> * <Numeric Expression>
    static InfixOperationAtom infixOperationAtom = new InfixOperationAtom("*");
    static FunctionMetaData functionMetaData = new FunctionMetaDataR(infixOperationAtom, "Multiplies two numbers.",
            DataType.NUMERIC, new FunctionParameterR[] { FunctionParameterR.param(DataType.NUMERIC, "Multiplicand").describedAs("Multiplicand"),
                    FunctionParameterR.param(DataType.NUMERIC, "Multiplier").describedAs("Multiplier") })
            .withTextKey("Multiply.Operation")
            .caption("Multiply Operation");

    public MultiplyOperatorDef() {
        super(functionMetaData);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        final Calc<?> calc0 = compiler.compileScalar(call.getArg(0));
        final Calc<?> calc1 = compiler.compileScalar(call.getArg(1));
        return new MultiplyCalc(call.getType(), calc0, calc1);
    }

}
