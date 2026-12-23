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
package org.eclipse.daanse.olap.function.def.tuple;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedTupleCalc;

/** A tuple of members and tuples, the tuples spread into their members; a null part makes the tuple null. */
public class SpreadTupleCalc extends AbstractNestedTupleCalc {

    private final Calc<?>[] parts;

    public SpreadTupleCalc(Type type, Calc<?>[] parts) {
        super(type, parts);
        this.parts = parts;
    }

    @Override
    public Member[] evaluateInternal(Evaluator evaluator) {
        List<Member> members = new ArrayList<>();
        for (Calc<?> part : parts) {
            if (part instanceof MemberCalc memberCalc) {
                Member member = memberCalc.evaluate(evaluator);
                if (member == null || member.isNull()) {
                    return null;
                }
                members.add(member);
            } else {
                Member[] tuple = ((org.eclipse.daanse.olap.api.calc.TupleCalc) part).evaluate(evaluator);
                if (tuple == null) {
                    return null;
                }
                for (Member member : tuple) {
                    if (member == null || member.isNull()) {
                        return null;
                    }
                    members.add(member);
                }
            }
        }
        return members.toArray(Member[]::new);
    }
}
