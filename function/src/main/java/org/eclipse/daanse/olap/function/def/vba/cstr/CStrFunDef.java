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
package org.eclipse.daanse.olap.function.def.vba.cstr;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;

/** {@code CStr(<Value>)}: the value as a text, as Analysis Services writes it (see CStrCalc). */
public class CStrFunDef extends AbstractFunctionDefinition {

    static final FunctionOperationAtom ATOM = new FunctionOperationAtom("CStr");
    static final FunctionMetaData METADATA = new FunctionMetaDataR(ATOM,
            "Returns an expression that has been converted to a Variant of subtype String.", DataType.STRING,
            new FunctionParameterR[] {
                    FunctionParameterR.param(DataType.VALUE, "Expression").describedAs("Expression") })
            .withTextKey("CStr").caption("CStr Function");

    public CStrFunDef() {
        super(METADATA);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        return new CStrCalc(call.getType(), compiler.compileScalar(call.getArg(0)));
    }
}
