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
package org.eclipse.daanse.olap.function.def.vba.clng;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.function.def.vba.cint.CLngCalcs;

/**
 * {@code CLng(<Value>)}: the value as a whole number, a half rounding to the even neighbour, as Analysis Services
 * answers (CLng(2.5) 2, CLng(3.5) 4, CLng("1,234") 1234, beyond 32 bits an error) -- the same as CInt, whose whole
 * numbers have 32 bits here too.
 */
public class CLngFunDef extends AbstractFunctionDefinition {

    static final FunctionOperationAtom ATOM = new FunctionOperationAtom("CLng");
    static final FunctionMetaData METADATA = new FunctionMetaDataR(ATOM,
            "Returns an expression that has been converted to a Variant of subtype Long.", DataType.INTEGER,
            new FunctionParameterR[] {
                    FunctionParameterR.param(DataType.VALUE, "Expression").describedAs("Expression") })
            .withTextKey("CLng").caption("CLng Function");

    public CLngFunDef() {
        super(METADATA);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        return CLngCalcs.of(call.getType(), compiler.compileScalar(call.getArg(0)));
    }
}
