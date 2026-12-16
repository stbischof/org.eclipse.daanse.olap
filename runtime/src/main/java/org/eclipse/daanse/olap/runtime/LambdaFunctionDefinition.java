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
package org.eclipse.daanse.olap.runtime;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.execution.QueryCanceledException;
import org.eclipse.daanse.olap.api.execution.QueryTimeoutException;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedUnknownCalc;
import org.eclipse.daanse.olap.exceptions.ResultLimitExceededException;
import org.eclipse.daanse.olap.fun.FunUtil;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.core.FunctionMetaDataR;
import org.eclipse.daanse.olap.function.core.FunctionParameterR;
import org.eclipse.daanse.olap.metadata.model.FunctionDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;

/** An MDX function whose body is a Java function of the catalog description. */
public class LambdaFunctionDefinition extends AbstractFunctionDefinition {

    private final FunctionDef def;

    public LambdaFunctionDefinition(FunctionDef def) {
        super(metaData(def));
        this.def = def;
    }

    private static FunctionMetaData metaData(FunctionDef def) {
        FunctionParameterR[] parameters = new FunctionParameterR[def.parameters().size()];
        for (int i = 0; i < parameters.length; i++) {
            parameters[i] = FunctionParameterR.param(dataType(def.parameters().get(i)), "arg" + (i + 1));
        }
        return new FunctionMetaDataR(new FunctionOperationAtom(def.name()),
                def.description() == null ? "A function of the catalog." : def.description(),
                dataType(def.returns()), parameters);
    }

    private static DataType dataType(ValueKind kind) {
        return switch (kind) {
        case STRING -> DataType.STRING;
        case INTEGER -> DataType.INTEGER;
        case NUMERIC -> DataType.NUMERIC;
        case BOOLEAN -> DataType.LOGICAL;
        case DATE, TIME, TIMESTAMP -> DataType.DATE_TIME;
        };
    }

    @Override
    public Calc<?> compileCall(ResolvedFunCall call, ExpressionCompiler compiler) {
        List<Calc<?>> arguments = new ArrayList<>();
        for (int i = 0; i < call.getArgCount(); i++) {
            arguments.add(compiler.compileExactScalar(call.getArg(i)));
        }
        return new AbstractNestedUnknownCalc(call.getType(), arguments.toArray(new Calc[0])) {
            @Override
            public Object evaluateInternal(Evaluator evaluator) {
                Object[] values = new Object[arguments.size()];
                for (int i = 0; i < values.length; i++) {
                    Object value = arguments.get(i).evaluate(evaluator);
                    if (value == NotLoaded.INSTANCE) {
                        return value; // a cell is still being fetched; this pass is evaluated again
                    }
                    values[i] = value instanceof Number number ? Double.valueOf(number.doubleValue()) : value;
                }
                try {
                    return def.body().apply(values);
                } catch (ResultLimitExceededException
                        | QueryCanceledException
                        | QueryTimeoutException e) {
                    throw e; // a cancel or a timeout ends the query, not the cell
                } catch (RuntimeException e) {
                    // the body's failure is this cell's error, with the body's words
                    throw FunUtil.newEvalException(null,
                            def.name() + ": " + (e.getMessage() == null ? e.toString() : e.getMessage()));
                }
            }
        };
    }
}
