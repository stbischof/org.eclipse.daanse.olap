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
package org.eclipse.daanse.olap.function.def.member;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.calc.IntegerCalc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.fun.MemberNavigation;

public class AncestorsCalc extends AbstractNestedTupleListCalc {

    protected AncestorsCalc(Type type, final MemberCalc memberCalc, final IntegerCalc distanceCalc) {
        super(type, memberCalc, distanceCalc);
    }

    @Override
    public TupleList evaluateInternal(Evaluator evaluator) {
        Member member = getChildCalc(0, MemberCalc.class).evaluate(evaluator);
        Integer distance = getChildCalc(1, IntegerCalc.class).evaluate(evaluator);
        // the set of the one ancestor at that distance, as SSAS answers it ("the ancestor at the specified
        // distance"); beyond the top, or at no distance, it is empty -- Mondrian gave every ancestor up to
        // there and filled the steps above the top with nothing
        List<Member> ancestors = new ArrayList<>();
        if (distance != null && distance > 0) {
            Member ancestor = MemberNavigation.ancestor(evaluator, member, distance, null);
            if (ancestor != null && !ancestor.isNull()) {
                ancestors.add(ancestor);
            }
        }
        return TupleCollections.asTupleList(ancestors);
    }

}
