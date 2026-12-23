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
package org.eclipse.daanse.olap.function.def.member.strtomember;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedMemberCalc;
import org.eclipse.daanse.olap.exceptions.EmptyExpressionWasSpecifiedException;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.function.def.strtoset.StrToSetExpressionCalc;
import org.eclipse.daanse.olap.query.NamesFromText;

public class StrToMemberCalc extends AbstractNestedMemberCalc{

    static final String CONSTRAINED_VIOLATED =
            "The restrictions imposed by the CONSTRAINED flag in the STRTOMEMBER function were violated.";

    private final boolean constrained;

    protected StrToMemberCalc(Type type, final StringCalc stringCalc) {
        this(type, stringCalc, false);
    }

    protected StrToMemberCalc(Type type, final StringCalc stringCalc, boolean constrained) {
        super(type, stringCalc);
        this.constrained = constrained;
    }

    @Override
    public Member evaluateInternal(Evaluator evaluator) {
        String memberName =
            getChildCalc(0, StringCalc.class).evaluate(evaluator);
        if (memberName == null) {
            throw new DaanseEvaluationException(new EmptyExpressionWasSpecifiedException());
        }
        // Under CONSTRAINED the text names a member and nothing else (SSAS's wording); without it a text that goes on after
        // the member fails as unexpected text (NamesFromText.nothingAfter).
        if (constrained && !StrToSetExpressionCalc.namesMembersOnly(
                evaluator.getQuery().getConnection().parseExpression(memberName))) {
            throw new OlapRuntimeException(CONSTRAINED_VIOLATED);
        }
        return NamesFromText.parseMember(evaluator, memberName, null);
    }

}
