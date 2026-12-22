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
package org.eclipse.daanse.olap.function.def.set;

import java.util.List;

import org.eclipse.daanse.mdx.model.api.expression.operation.PlainPropertyOperationAtom;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.TupleCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.type.LevelType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.NullSemantics;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.query.component.UnresolvedFunCallImpl;

/**
 * Compiled expression to implement the MDX set function, { ...
 * }, applied to a set of tuples, as a list.
 *
 * The set function can contain expressions which yield sets together
 * with expressions which yield individual tuples, provided that
 * they all have the same type. It automatically removes null
 * or partially-null tuples from the list.
 *
 * Also, does not process high-cardinality dimensions specially.
 */
public class SetListCalc  extends AbstractNestedTupleListCalc {
    /** One part of the set: appends its tuples to the list of the evaluation it is called in. */
    private interface Part {
        void appendTo(TupleList result, Evaluator evaluator);
    }

    private final Part[] parts;
    private final Calc<?>[] partCalcs;

    public SetListCalc(
        Type type,
        Expression[] args,
        ExpressionCompiler compiler,
        List<ResultStyle> resultStyles)
    {
        super(type, null);
        partCalcs = new Calc<?>[args.length];
        parts = new Part[args.length];
        for (int i = 0; i < args.length; i++) {
            parts[i] = createPart(i, args[i], compiler, resultStyles);
        }
    }

    @Override
    public Calc<?>[] getChildCalcs() {
        return partCalcs;
    }

    private Part createPart(
        int i,
        Expression arg,
        ExpressionCompiler compiler,
        List<ResultStyle> resultStyles)
    {
        final Type type = arg.getType();
        if (type instanceof SetType) {
            // TODO use resultStyles
            final TupleListCalc tupleListCalc = compiler.compileList(arg);
            partCalcs[i] = tupleListCalc;
            return (result, evaluator) -> {
                TupleList list = tupleListCalc.evaluate(evaluator);
                // Add only tuples which are not null. Tuples with
                // any null members are considered null.
                outer:
                for (List<Member> members : list) {
                    for (Member member : members) {
                        if (member == null || member.isNull()) {
                            continue outer;
                        }
                    }
                    result.add(members);
                }
            };
        } else if (type instanceof LevelType) {
            UnresolvedFunCallImpl unresolvedFunCall = new UnresolvedFunCallImpl(
                    new PlainPropertyOperationAtom("Members"),
                    new Expression[] {arg});
            final TupleListCalc tupleListCalc = compiler.compileList(unresolvedFunCall.accept(compiler.getValidator()));
            partCalcs[i] = tupleListCalc;
            return (result, evaluator) -> result.addAll(tupleListCalc.evaluate(evaluator));
        } else if (type.getArity() == 1 && arg instanceof MemberType) {
            final MemberCalc memberCalc = compiler.compileMember(arg);
            partCalcs[i] = memberCalc;
            return (result, evaluator) -> {
                // Don't add null or partially null tuple to result.
                Member member = memberCalc.evaluate(evaluator);
                if (member != null && !member.isNull()) {
                    result.addTuple(new Member[] {member});
                }
            };
        } else {
            final TupleCalc tupleCalc = compiler.compileTuple(arg);
            partCalcs[i] = tupleCalc;
            return (result, evaluator) -> {
                // Don't add null or partially null tuple to result.
                Member[] members = tupleCalc.evaluate(evaluator);
                if (members != null && !NullSemantics.tupleContainsNullMember(members)) {
                    result.addTuple(members);
                }
            };
        }
    }

    /**
     * A list of its own per evaluation: a set literal is evaluated again while it is being evaluated when a slicer
     * member aggregates a set whose order reads a measure over this literal, and one buffer for all evaluations
     * then held the inner evaluation's tuples beside the outer's -- Aggregate counted every member twice.
     */
    @Override
    public TupleList evaluateInternal(final Evaluator evaluator) {
        TupleList result = TupleCollections.createList(getType().getArity());
        for (Part part : parts) {
            part.appendTo(result, evaluator);
        }
        return result;
    }
}
