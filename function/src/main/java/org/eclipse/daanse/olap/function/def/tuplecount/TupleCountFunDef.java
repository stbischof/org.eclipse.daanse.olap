/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.tuplecount;

import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.calc.base.constant.ConstantIntegerCalc;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;

/**
 * Tuple.Count: the number of members of a tuple, known from its type, as Analysis Services answers:
 * Root(d).Count is the number of hierarchies of d.
 */
public class TupleCountFunDef extends AbstractFunctionDefinition {

    static final PlainPropertyOperationAtom ATOM = new PlainPropertyOperationAtom("Count");

    static final FunctionMetaData METADATA = new FunctionMetaDataR(ATOM, "Returns the number of members of a tuple.",
            DataType.NUMERIC, new FunctionParameterR[] { FunctionParameterR.param(DataType.TUPLE).describedAs("Tuple") })
            .withTextKey("Tuple.Count.Property").caption("Tuple.Count Property");

    public TupleCountFunDef() {
        super(METADATA);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        return new ConstantIntegerCalc(NumericType.INSTANCE, ((TupleType) call.getArg(0).getType()).getArity());
    }
}
