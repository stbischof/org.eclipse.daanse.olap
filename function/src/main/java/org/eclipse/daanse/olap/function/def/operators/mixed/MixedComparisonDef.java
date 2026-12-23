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
package org.eclipse.daanse.olap.function.def.operators.mixed;

import java.util.function.IntPredicate;

import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;

/**
 * A comparison of a text with a value of another kind, {@code <Value> op <Value>}: SSAS compares values of different
 * kinds by the order of their kinds, every number before every text, without converting and without an error
 * ({@code 5 > "3"} is false, {@code 5 < "abc"} true, {@code Sales > "abc"} false).
 * Values of one kind keep the typed operators.
 */
public class MixedComparisonDef extends AbstractFunctionDefinition {

    private final IntPredicate holds;

    public MixedComparisonDef(String operator, String caption, IntPredicate holds) {
        super(new FunctionMetaDataR(new InfixOperationAtom(operator),
                "Compares a text with a value of another kind by the order of their kinds.", DataType.LOGICAL,
                new FunctionParameterR[] { FunctionParameterR.param(DataType.VALUE, "Value1").describedAs("First Value"),
                        FunctionParameterR.param(DataType.VALUE, "Value2").describedAs("Second Value") })
                .caption(caption));
        this.holds = holds;
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        return new MixedComparisonCalc(call.getType(), compiler.compileExactScalar(call.getArg(0)),
                compiler.compileExactScalar(call.getArg(1)), holds);
    }
}
