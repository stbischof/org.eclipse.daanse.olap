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
package org.eclipse.daanse.olap.function.def.strtoset;

import java.util.List;

import org.eclipse.daanse.mdx.model.api.expression.operation.BracesOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.ParenthesesOperationAtom;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.FunctionCall;
import org.eclipse.daanse.olap.api.query.component.Id;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.exceptions.EmptyExpressionWasSpecifiedException;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.function.def.set.SetFunDef;

/**
 * SSAS's {@code StrToSet(Set_Specification [, CONSTRAINED])}: the text is an MDX set expression, read when the
 * calc runs -- parsed, validated in the query and compiled for the evaluator at hand -- so the set takes the hierarchies
 * its text names. A member or tuple text is the set of it. Under CONSTRAINED the text may only name members (braces,
 * tuples, member names); anything else fails with SSAS's message.
 */
public class StrToSetExpressionCalc extends AbstractNestedTupleListCalc {

    static final String CONSTRAINED_VIOLATED =
            "The restrictions imposed by the CONSTRAINED flag in the STRTOSET function were violated.";

    private final boolean constrained;

    protected StrToSetExpressionCalc(Type type, StringCalc stringCalc, boolean constrained) {
        super(type, stringCalc);
        this.constrained = constrained;
    }

    @Override
    public TupleList evaluateInternal(Evaluator evaluator) {
        String text = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        if (text == null) {
            throw new DaanseEvaluationException(new EmptyExpressionWasSpecifiedException());
        }
        Query query = evaluator.getQuery();
        Expression parsed = query.getConnection().parseExpression(text);
        if (constrained && !namesMembersOnly(parsed)) {
            throw new OlapRuntimeException(CONSTRAINED_VIOLATED);
        }
        Validator validator = query.createValidator();
        Expression resolved = validator.validate(parsed, false);
        if (!(resolved.getType() instanceof SetType)) {
            resolved = validator.validate(SetFunDef.wrapAsSet(resolved), false);
        }
        // compiled for the evaluator at hand: the query's own compiler would bind its statement anew
        ExpressionCompiler compiler = query.getConnection().getContext().getExpressionCompilerFactory()
                .createExpressionCompiler(evaluator, validator, List.of(ResultStyle.LIST, ResultStyle.MUTABLE_LIST));
        return compiler.compileList(resolved).evaluate(evaluator);
    }

    /** Braces, tuples and member names only: what SSAS admits under CONSTRAINED. */
    public static boolean namesMembersOnly(Expression expression) {
        if (expression instanceof Id) {
            return true;
        }
        if (expression instanceof FunctionCall call && (call.getOperationAtom() instanceof BracesOperationAtom
                || call.getOperationAtom() instanceof ParenthesesOperationAtom)) {
            for (Expression arg : call.getArgs()) {
                if (!namesMembersOnly(arg)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }
}
