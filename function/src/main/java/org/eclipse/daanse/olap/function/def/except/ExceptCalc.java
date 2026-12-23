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
package org.eclipse.daanse.olap.function.def.except;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.ArrayTupleList;

public class ExceptCalc extends AbstractNestedTupleListCalc {

    private final boolean all;

    public ExceptCalc(Type type, TupleListCalc listCalc0, TupleListCalc listCalc1) {
        this(type, listCalc0, listCalc1, false);
    }

    public ExceptCalc(Type type, TupleListCalc listCalc0, TupleListCalc listCalc1, boolean all) {
        super(type, listCalc0, listCalc1);
        this.all = all;
    }

    @Override
    public TupleList evaluateInternal(Evaluator evaluator) {
        TupleList list0 = getChildCalc(0, TupleListCalc.class).evaluate(evaluator);
        TupleList list1 = getChildCalc(1, TupleListCalc.class).evaluate(evaluator);
        // always a fresh list: the answer is MUTABLE_LIST, and handing an input through let a caller's
        // change reach the next evaluation
        final Set<List<Member>> excluded = new HashSet<>(list1);
        final Set<List<Member>> seen = all ? null : new HashSet<>();
        final TupleList result = new ArrayTupleList(list0.getArity(), list0.size());
        for (List<Member> tuple : list0) {
            if (!excluded.contains(tuple) && (all || seen.add(tuple))) {
                result.add(tuple);
            }
        }
        return result;
    }

}
