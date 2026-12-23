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
package org.eclipse.daanse.olap.function.def.logical;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.TupleCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;

public class IsFunDef extends AbstractFunctionDefinition {

    public IsFunDef(FunctionMetaData functionMetaData) {
        super(functionMetaData);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        final DataType category = call.getArg(0).getCategory();
        switch (category) {
        case TUPLE:
            final TupleCalc tupleCalc0 = compiler.compileTuple(call.getArg(0));
            final TupleCalc tupleCalc1 = compiler.compileTuple(call.getArg(1));
            return new IsCalcForTuple(call.getType(), tupleCalc0, tupleCalc1);
        default:
            // the resolver lets two elements of different kinds meet (a hierarchy IS a dimension): they are
            // compared like any two objects and are not the same; an assert here ended the query instead
            final Calc<?> calc0 = compiler.compile(call.getArg(0));
            final Calc<?> calc1 = compiler.compile(call.getArg(1));
            return new IsCalc(call.getType(), calc0, calc1);
        }
    }

}
