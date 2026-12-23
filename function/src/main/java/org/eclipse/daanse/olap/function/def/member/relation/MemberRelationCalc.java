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
package org.eclipse.daanse.olap.function.def.member.relation;

import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedBooleanCalc;

public class MemberRelationCalc extends AbstractNestedBooleanCalc {

    private final MemberRelation relation;

    protected MemberRelationCalc(Type type, MemberRelation relation, MemberCalc... memberCalcs) {
        super(type, memberCalcs);
        this.relation = relation;
    }

    @Override
    public Boolean evaluateInternal(Evaluator evaluator) {
        Member member = getChildCalc(0, MemberCalc.class).evaluate(evaluator);
        Member other = getChildCalcs().length > 1 ? getChildCalc(1, MemberCalc.class).evaluate(evaluator) : null;
        if (member == null || member.isNull() || getChildCalcs().length > 1 && (other == null || other.isNull())) {
            return false;
        }
        return relation.holds(member, other, evaluator.getCatalogReader());
    }
}
