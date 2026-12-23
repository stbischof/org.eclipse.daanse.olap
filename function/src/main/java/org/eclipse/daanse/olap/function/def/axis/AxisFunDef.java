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
package org.eclipse.daanse.olap.function.def.axis;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.NumericLiteral;
import org.eclipse.daanse.olap.api.query.component.QueryAxis;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;

/** The definition of {@code Axis(n)}: its tuples have no hierarchy known before the query runs. */
public class AxisFunDef extends AbstractFunctionDefinition {

    public AxisFunDef(FunctionMetaData functionMetaData) {
        super(functionMetaData);
    }

    /**
     * The type of the axis named by a literal number, where that axis is typed already; else a set of members of
     * no known hierarchy -- a set without an element type is no type the expression cache can wrap.
     */
    @Override
    public Type getResultType(Validator validator, Expression[] args) {
        if (args.length == 1 && args[0] instanceof NumericLiteral literal
                && validator.getQuery() != null) {
            int n = literal.getIntValue();
            QueryAxis[] axes = validator.getQuery().getAxes();
            if (n >= 0 && n < axes.length && axes[n].getSet() != null) {
                try {
                    Type type = axes[n].getSet().getType();
                    if (type instanceof SetType) {
                        return type;
                    }
                } catch (RuntimeException notYetTyped) {
                    // an axis later in the text is typed after this one
                }
            }
        }
        return new SetType(MemberType.Unknown);
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        final IntegerCalc index = compiler.compileInteger(call.getArg(0));
        return new AxisCalc(call.getType(), index);
    }
}
