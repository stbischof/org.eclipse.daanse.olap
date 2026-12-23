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
package org.eclipse.daanse.olap.function.def.iif;

import org.eclipse.daanse.olap.api.calc.DimensionCalc;
import org.eclipse.daanse.olap.api.calc.HierarchyCalc;
import org.eclipse.daanse.olap.api.calc.compiler.CompileRequest;
import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIteratorCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.DimensionType;
import org.eclipse.daanse.olap.api.type.HierarchyType;
import org.eclipse.daanse.olap.api.type.LevelType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.api.type.ScalarType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedDimensionCalc;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedHierarchyCalc;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedLevelCalc;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedMemberCalc;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.util.type.TypeUtil;

public class IifFunDef extends AbstractFunctionDefinition {
    /**
     * Creates an IifFunDef.
     *
     * @param functionMetaData FunctionMetaData
     */
    public IifFunDef(FunctionMetaData functionMetaData)
    {
        super(functionMetaData);
    }

    @Override
    public Type getResultType(Validator validator, Expression[] args) {
        // This is messy. We have already decided which variant of Iif to use,
        // and that involves some upcasts. For example, Iif(b, n, NULL) resolves
        // to the type of n. We don't want to throw it away and take the most
        // general type. So, for scalar types we create a type based on
        // returnCategory.
        //
        // But for dimensional types (member, level, hierarchy, dimension,
        // tuple) we want to preserve as much type information as possible, so
        // we recompute the type based on the common types of all args.
        //
        // FIXME: We should pass more info into this method, such as the list
        // of conversions computed while resolving overloadings.
        switch (getFunctionMetaData().returnCategory()) {
        case NUMERIC:
            return NumericType.INSTANCE;
        case STRING:
            return StringType.INSTANCE;
        case LOGICAL:
            return BooleanType.INSTANCE;
        case VALUE:
            // a text beside a number: the value of the chosen branch as it is
            return ScalarType.INSTANCE;
        default:
            Type common = TypeUtil.computeCommonType(true, args[1].getType(), args[2].getType());
            // branches without a common type -- a hierarchy beside another dimension -- give an element of the
            // category not known before the condition is (no type at all failed the call)
            return common != null ? common : switch (getFunctionMetaData().returnCategory()) {
            case DIMENSION -> DimensionType.Unknown;
            case HIERARCHY -> HierarchyType.Unknown;
            case LEVEL -> LevelType.Unknown;
            case MEMBER -> MemberType.Unknown;
            default -> null;
            };
        }
    }

    @Override
    public Calc<?> compileCall( ResolvedFunCall call, ExpressionCompiler compiler) {
        final BooleanCalc booleanCalc =
            compiler.compileBoolean(call.getArg(0));
        final Calc<?> calc1 =
            compiler.compile(call.getArg(1), CompileRequest.as(call.getType(), ResultStyle.ANY_LIST));
        final Calc<?> calc2 =
            compiler.compile(call.getArg(2), CompileRequest.as(call.getType(), ResultStyle.ANY_LIST));
        if (call.getType() instanceof SetType) {
            if (calc1 instanceof TupleListCalc tlc) {

                return new IifSetTypeListCalc(call.getType(), booleanCalc, calc1, calc2);
            } else if (calc1 instanceof TupleIteratorCalc tlc) {

                return new IifSetTypeIterableCalcCalc(call.getType(), booleanCalc, calc1, calc2);
            } else {
                throw new IllegalArgumentException(
                    "Iif: unexpected type for first argument: " + calc1);
            }
        } else {
            return typed(call, booleanCalc, calc1, calc2, compiler);
        }
    }

    /**
     * The calc of an IIf over elements answers as the typed calc its callers cast to (.Name, .Members,
     * .CurrentMember cast to a MemberCalc, HierarchyCalc, ...), not as an untyped calc those casts fail on. A
     * hierarchy beside a dimension makes the result a dimension.
     */
    private Calc<?> typed(ResolvedFunCall call, BooleanCalc condition, Calc<?> calc1, Calc<?> calc2, ExpressionCompiler compiler) {
        Type type = call.getType();
        Type t1 = call.getArg(1).getType();
        Type t2 = call.getArg(2).getType();
        if (type instanceof DimensionType || t1 instanceof DimensionType
                || t2 instanceof DimensionType) {
            final DimensionCalc d1 = dimensionOf(call.getArg(1), compiler);
            final DimensionCalc d2 = dimensionOf(call.getArg(2), compiler);
            Type dimensionType = type instanceof DimensionType ? type : DimensionType.Unknown;
            return new AbstractNestedDimensionCalc(dimensionType, condition, d1, d2) {
                @Override
                public Dimension evaluateInternal(Evaluator evaluator) {
                    return (condition.evaluate(evaluator) ? d1 : d2).evaluate(evaluator);
                }
            };
        }
        if (type instanceof HierarchyType) {
            return new AbstractNestedHierarchyCalc(type, condition, calc1, calc2) {
                @Override
                public Hierarchy evaluateInternal(Evaluator evaluator) {
                    return (Hierarchy) (condition.evaluate(evaluator) ? calc1 : calc2).evaluate(evaluator);
                }
            };
        }
        if (type instanceof LevelType) {
            return new AbstractNestedLevelCalc(type, condition, calc1, calc2) {
                @Override
                public Level evaluateInternal(Evaluator evaluator) {
                    return (Level) (condition.evaluate(evaluator) ? calc1 : calc2).evaluate(evaluator);
                }
            };
        }
        if (type instanceof MemberType) {
            return new AbstractNestedMemberCalc(type, condition, calc1, calc2) {
                @Override
                public Member evaluateInternal(Evaluator evaluator) {
                    return (Member) (condition.evaluate(evaluator) ? calc1 : calc2).evaluate(evaluator);
                }
            };
        }
        return new IifCalc(type, condition, calc1, calc2) {
        };
    }

    /** The dimension a branch names: a dimension as itself, a hierarchy as its dimension. */
    private static DimensionCalc dimensionOf(Expression arg, ExpressionCompiler compiler) {
        if (arg.getType() instanceof DimensionType) {
            return compiler.compileDimension(arg);
        }
        final HierarchyCalc hierarchy = compiler.compileHierarchy(arg);
        return new AbstractNestedDimensionCalc(DimensionType.forType(arg.getType()), hierarchy) {
            @Override
            public Dimension evaluateInternal(Evaluator evaluator) {
                return hierarchy.evaluate(evaluator).getDimension();
            }
        };
    }
}
