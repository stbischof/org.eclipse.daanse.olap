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
package org.eclipse.daanse.olap.function.def.string;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;

/**
 * {@code UrlEscapeFragment(<String>)}: the escape of a text for a part of a URL, as Analysis Services has it,
 * which a report action uses for its parameters.
 */
public class UrlEscapeFragmentFunDef extends AbstractFunctionDefinition {

    static FunctionOperationAtom functionOperationAtom = new FunctionOperationAtom("UrlEscapeFragment");
    static FunctionMetaData functionMetaData = new FunctionMetaDataR(functionOperationAtom,
            "Escapes a string for a part of a URL.", DataType.STRING,
            new FunctionParameterR[] { FunctionParameterR.param(DataType.STRING, "String").describedAs("String") })
            .withTextKey("UrlEscapeFragment.Function").caption("UrlEscapeFragment Function");

    public UrlEscapeFragmentFunDef() {
        super(functionMetaData);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        return new UrlEscapeFragmentCalc(call.getType(), compiler.compileString(call.getArg(0)));
    }
}
