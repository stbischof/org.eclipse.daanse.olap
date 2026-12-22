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
package org.eclipse.daanse.olap.calc.base.type.tuplebase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.MemberCalc;
import org.eclipse.daanse.olap.api.calc.TupleCalc;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.value.CurrentValueUnknownCalc;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

/** The value of a member expression: the current cell, one member's value, or the value of several members. */
class MemberValueCalcsTest {

    static MemberCalc memberCalc(Member member) {
        MemberCalc calc = mock(MemberCalc.class);
        when(calc.evaluate(any())).thenReturn(member);
        when(calc.getType()).thenReturn(MemberType.Unknown);
        return calc;
    }



    @Test
    void theCurrentCellIsHandedThroughUnchangedAndDependsOnEveryHierarchy() {
        CurrentValueUnknownCalc current = new CurrentValueUnknownCalc(NumericType.INSTANCE);
        Evaluator evaluator = mock(Evaluator.class);
        Object error = new IllegalStateException("broken");
        when(evaluator.evaluateCurrent()).thenReturn(5, error, null);
        assertThat(current.evaluate(evaluator)).isEqualTo(5);
        assertThat(current.evaluate(evaluator)).isSameAs(error);
        assertThat(current.evaluate(evaluator)).isNull();
        assertThat(current.dependsOn(mock(Hierarchy.class))).isTrue();
    }

    /**
     * Each value calc saves the context, sets every member it read, evaluates the current cell and restores the
     * context afterwards, also when the evaluation throws: a member, an array of members and a tuple alike.
     */
    @Test
    void eachValueCalcSetsItsMembersEvaluatesAndRestoresAlsoWhenItThrows() {
        Member a = mock(Member.class);
        Member b = mock(Member.class);
        TupleCalc tuple = mock(TupleCalc.class);
        when(tuple.evaluate(any())).thenReturn(new Member[] { a, b });
        Map<String, Calc<?>> calcs = new LinkedHashMap<>();
        calcs.put("member", new MemberValueCalc(NumericType.INSTANCE, memberCalc(a), false));
        calcs.put("array", new MemberArrayValueCalc(NumericType.INSTANCE,
                new MemberCalc[] { memberCalc(a), memberCalc(b) }, false));
        calcs.put("tuple", new TupleValueCalc(NumericType.INSTANCE, tuple, false));

        for (var entry : calcs.entrySet()) {
            Evaluator evaluator = mock(Evaluator.class);
            when(evaluator.savepoint()).thenReturn(7);
            when(evaluator.evaluateCurrent()).thenReturn(3).thenThrow(new IllegalStateException("cell failed"));

            assertThat(entry.getValue().evaluate(evaluator)).as(entry.getKey()).isEqualTo(3);
            InOrder order = Mockito.inOrder(evaluator);
            order.verify(evaluator).savepoint();
            if (entry.getKey().equals("tuple")) {
                order.verify(evaluator).setContext(new Member[] { a, b });
            } else {
                order.verify(evaluator).setContext(a);
            }
            order.verify(evaluator).evaluateCurrent();
            order.verify(evaluator).restore(7);

            assertThatThrownBy(() -> entry.getValue().evaluate(evaluator)).as(entry.getKey())
                    .hasMessageContaining("cell failed");
            Mockito.verify(evaluator, Mockito.times(2).description(entry.getKey()))
                    .restore(7);
        }
    }
}
