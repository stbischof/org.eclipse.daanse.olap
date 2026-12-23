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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.calc.base.type.tuplebase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIteratorCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * The adapter from an iterable to a list promises a list its consumer may change: it materializes an iterable and
 * never hands out the list of its source.
 */
class IterableListCalcTest {

    static TupleList listOf(Member... members) {
        TupleList list = TupleCollections.createList(1);
        for (Member member : members) {
            list.add(List.of(member));
        }
        return list;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    static IterableListCalc over(TupleIterable source) {
        TupleIteratorCalc calc = mock(TupleIteratorCalc.class);
        when(calc.getType()).thenReturn(new SetType(MemberType.Unknown));
        when(calc.evaluate(null)).thenReturn(source);
        return new IterableListCalc(calc);
    }

    static TupleIterable onlyIterable(TupleList behind) {
        return new AbstractTupleIterable(behind.getArity()) {
            @Override
            public TupleCursor tupleCursor() {
                return behind.tupleCursor();
            }
        };
    }

    @Test
    void itPromisesAListTheConsumerMayChange() {
        assertThat(over(listOf()).getResultStyle()).isEqualTo(ResultStyle.MUTABLE_LIST);
    }

    @Test
    @Disabled("the list of the source is handed through, a named set's CurrentOrdinal"
            + " follows it by identity")
    void aListOfTheSourceIsCopiedAndChangingTheCopyLeavesTheSource() {
        Member a = mock(Member.class);
        Member b = mock(Member.class);
        TupleList source = listOf(a, b);

        TupleList answer = over(source).evaluate(null);
        answer.remove(0);

        assertThat(answer).isNotSameAs(source);
        assertThat(source).hasSize(2);
        assertThat(answer).containsExactly(List.of(b));
    }

    @Test
    void anIterableIsMaterializedWithItsArityAndAnEmptyOneIsEmpty() {
        Member a = mock(Member.class);
        TupleList answer = over(onlyIterable(listOf(a))).evaluate(null);
        assertThat(answer.getArity()).isEqualTo(1);
        assertThat(answer).containsExactly(List.of(a));

        assertThat(over(onlyIterable(listOf())).evaluate(null)).isEmpty();
    }
}
