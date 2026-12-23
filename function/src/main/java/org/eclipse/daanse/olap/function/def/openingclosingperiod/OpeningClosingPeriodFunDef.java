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
package org.eclipse.daanse.olap.function.def.openingclosingperiod;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.LevelCalc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.LevelType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NullType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.exceptions.FunctionMbrAndLevelHierarchyMismatchException;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.calc.base.type.hierarchy.HierarchyCurrentMemberFixedCalc;

public class OpeningClosingPeriodFunDef extends AbstractFunctionDefinition {
    private final boolean opening;



    public OpeningClosingPeriodFunDef(
        FunctionMetaData functionMetaData ,
        boolean opening)
    {
        super(functionMetaData);
        this.opening = opening;
    }

    @Override
    public Type getResultType(Validator validator, Expression[] args) {
        for (Expression arg : args) {
            if (arg.getType() instanceof NullType) {
                throw new OlapRuntimeException(
                        (opening ? "OpeningPeriod" : "ClosingPeriod") + ": Function does not support NULL member parameter");
            }
        }
        if (args.length == 0) {
            // With no args, the default implementation cannot
            // guess the hierarchy, so we supply the Time
            // dimension.
            Hierarchy defaultTimeHierarchy =
                validator.getQuery().getCube().getTimeHierarchy(
                        getFunctionMetaData().operationAtom().name());
            return MemberType.forHierarchy(defaultTimeHierarchy);
        }
        return super.getResultType(validator, args);
    }

    @Override
    public Calc<?> compileCall( ResolvedFunCall call, ExpressionCompiler compiler) {
        final Expression[] args = call.getArgs();
        final LevelCalc levelCalc;
        final MemberCalc memberCalc;
        Hierarchy defaultTimeHierarchy = null;
        switch (args.length) {
        case 0:
            defaultTimeHierarchy =
                compiler.getEvaluator().getCube()
                    .getTimeHierarchy(getFunctionMetaData().operationAtom().name());
            memberCalc =
                new HierarchyCurrentMemberFixedCalc(
                        MemberType.forHierarchy(defaultTimeHierarchy),
                    defaultTimeHierarchy);
            levelCalc = null;
            break;
        case 1:
            // ClosingPeriodResolved/OpeningPeriodResolved declare (Member) and (Level) as two separate one-arg
            // overloads (see their own Javadoc), each constructing its own OpeningClosingPeriodFunDef instance with a
            // distinct FunctionMetaData. A genuine one-arg Member call must not be silently reinterpreted as a Level
            // with an implicit default-Time member, or the member argument passed in is discarded entirely and a
            // completely unrelated dimension's current member is used instead. The argument's own type decides: a
            // member expression takes the member path, and so does a hierarchy or dimension argument, as that
            // hierarchy's current member (the member overload). Only a level takes the level path.
            final Type argType = call.getArg(0).getType();
            if (getFunctionMetaData().parameters()[0].dataType() == DataType.MEMBER
                    && argType instanceof MemberType) {
                levelCalc = null;
                memberCalc = compiler.compileMember(call.getArg(0));
            } else if (!(argType instanceof LevelType) && argType.getHierarchy() != null) {
                levelCalc = null;
                memberCalc = new HierarchyCurrentMemberFixedCalc(
                        MemberType.forHierarchy(argType.getHierarchy()), argType.getHierarchy());
            } else {
                defaultTimeHierarchy =
                    compiler.getEvaluator().getCube()
                        .getTimeHierarchy(getFunctionMetaData().operationAtom().name());
                levelCalc = compiler.compileLevel(call.getArg(0));
                memberCalc =
                    new HierarchyCurrentMemberFixedCalc(
                            MemberType.forHierarchy(defaultTimeHierarchy),
                        defaultTimeHierarchy);
            }
            break;
        default:
            levelCalc = compiler.compileLevel(call.getArg(0));
            memberCalc = compiler.compileMember(call.getArg(1));
            break;
        }

        // Make sure the member and the level come from the same dimension.
        if (levelCalc != null) {
            final Dimension memberDimension =
                memberCalc.getType().getDimension();
            final Dimension levelDimension = levelCalc.getType().getDimension();
            if (!memberDimension.equals(levelDimension)) {
                throw new FunctionMbrAndLevelHierarchyMismatchException(
                        opening ? "OpeningPeriod" : "ClosingPeriod",
                        levelDimension.getUniqueName(),
                        memberDimension.getUniqueName());
            }
        }
        return new OpeningClosingPeriodCalc(
                call.getType(), levelCalc, memberCalc, opening);
    }
}