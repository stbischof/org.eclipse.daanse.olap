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
package org.eclipse.daanse.olap.function.def.set.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractTupleIterable;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.junit.jupiter.api.Test;

/** A native evaluator that answers Filter with a plain iterable: the filter hands out its tuples as a list. */
class ANativeAnswerAsAnIterableTest {

    @Test
    void thePlainIterableBecomesTheList() {
        Member a = mock(Member.class, "a");
        Member b = mock(Member.class, "b");
        TupleList tuples = TupleCollections.createList(1);
        tuples.addTuple(a);
        tuples.addTuple(b);
        AbstractTupleIterable plain = new AbstractTupleIterable(1) {
            @Override
            public TupleCursor tupleCursor() {
                return tuples.tupleCursor();
            }
        };
        NativeEvaluator nativeEvaluator = mock(NativeEvaluator.class);
        when(nativeEvaluator.execute(ResultStyle.ITERABLE)).thenReturn(plain);
        CatalogReader reader = mock(CatalogReader.class);
        when(reader.getNativeSetEvaluator(any(), any(), any(), any())).thenReturn(nativeEvaluator);
        Evaluator evaluator = mock(Evaluator.class);
        when(evaluator.getCatalogReader()).thenReturn(reader);
        ResolvedFunCall call = mock(ResolvedFunCall.class);
        SetType type = new SetType(MemberType.Unknown);
        when(call.getType()).thenReturn(type);
        BaseListFilterCalc filter = new BaseListFilterCalc(call, new Calc<?>[0]) {
            @Override
            protected TupleList makeList(Evaluator e) {
                throw new AssertionError("the native answer is taken");
            }
        };

        TupleList list = filter.evaluateInternal(evaluator);

        assertThat(list).hasSize(2);
        assertThat(list.get(0)).containsExactly(a);
        assertThat(list.get(1)).containsExactly(b);
    }
}
