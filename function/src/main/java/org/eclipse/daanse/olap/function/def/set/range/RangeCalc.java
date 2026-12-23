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
package org.eclipse.daanse.olap.function.def.set.range;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.fun.MemberNavigation;

public class RangeCalc extends AbstractNestedTupleListCalc {

    protected RangeCalc(Type type, MemberCalc... calcs) {
        super(type, calcs);
    }

    @Override
    public TupleList evaluateInternal(Evaluator evaluator) {
        final Member member0 = getChildCalc(0, MemberCalc.class).evaluate(evaluator);
        final Member member1 = getChildCalc(1, MemberCalc.class).evaluate(evaluator);
        if (member0.isNull() && member1.isNull()) {
            return TupleCollections.emptyList(1);
        }
        if (member0.isNull() || member1.isNull()) {
            // an end that is the null member is open: the range runs to the start or the end of the other end's level,
            // as Analysis Services reads it; Mondrian gave the empty set
            final Member given = member0.isNull() ? member1 : member0;
            final List<Member> level = evaluator.getCatalogReader().getLevelMembers(given.getLevel(), false);
            final int at = level.indexOf(given);
            if (at < 0) {
                return TupleCollections.emptyList(1);
            }
            return new UnaryTupleList(new ArrayList<>(member0.isNull() ? level.subList(0, at + 1)
                    : level.subList(at, level.size())));
        }
        if (member0.getLevel() != member1.getLevel()) {
            throw evaluator.newEvalException(RangeFunDef.functionMetaData, "Members must belong to the same level");
        }
        return new UnaryTupleList(MemberNavigation.memberRange(evaluator, member0, member1));
    }

}
