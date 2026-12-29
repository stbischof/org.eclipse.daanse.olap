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
package org.eclipse.daanse.olap.function.def.caption.member;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedStringCalc;
import org.eclipse.daanse.olap.fun.MemberCaptions;

public class CaptionCalc extends AbstractNestedStringCalc {

    protected CaptionCalc(Type type, final MemberCalc memberCalc) {
        super(type, memberCalc);
    }

    @Override
    public String evaluateInternal(Evaluator evaluator) {
        final Member member = getChildCalc(0, MemberCalc.class).evaluate(evaluator);
        // the null member has no name, unique name or caption in MDX: an empty cell, as in Analysis Services; axes
        // and rowsets still show it as nullMemberRepresentation says
        if (member.isNull()) {
            return null;
        }
        // the caption in the language of the connection, as for a dimension, hierarchy or level
        return MemberCaptions.inLanguage(member,
                evaluator.getQuery().getConnection().getLocale());
    }

}
