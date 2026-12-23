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
package org.eclipse.daanse.olap.function.def.strtotuple;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedMemberCalc;
import org.eclipse.daanse.olap.exceptions.EmptyExpressionWasSpecifiedException;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.query.NamesFromText;

public class StrToTupleMemberTypeCalc extends AbstractNestedMemberCalc{

    private final Hierarchy hierarchy;

    protected StrToTupleMemberTypeCalc(Type type, StringCalc stringCalc, final Hierarchy hierarchy) {
        super(type, stringCalc);
        this.hierarchy = hierarchy;
    }

    @Override
    public Member evaluateInternal(Evaluator evaluator) {
        String string = getChildCalc(0, StringCalc.class).evaluate(evaluator);
        if (string == null) {
            throw new DaanseEvaluationException(new EmptyExpressionWasSpecifiedException());
        }
        return NamesFromText.parseMember(evaluator, unbracketed(string), hierarchy);
    }

    /**
     * A tuple of one member may stand in its brackets, ([Product].[Category].[Boats]), as Analysis Services reads it
     * the member was read from the text as it stood, and the
     * bracket was no member.
     */
    static String unbracketed(String text) {
        String stripped = text.strip();
        return stripped.length() > 1 && stripped.charAt(0) == '(' && stripped.charAt(stripped.length() - 1) == ')'
                ? stripped.substring(1, stripped.length() - 1) : text;
    }

}
