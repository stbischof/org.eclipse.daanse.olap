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
package org.eclipse.daanse.olap.function.def.rank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.testkit.assertions.CompiledExpression;
import org.eclipse.daanse.olap.function.TestCatalogExpressions;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** The sorted set that three-argument Rank looks its places up in, asked for the three cities of one region. */
class SortedSetBehindRankTest {

    private static final String THREE_CITIES = "[Geo].[All Geo].[South].Children";

    @Nested
    class WhenEveryKeyGivesAValue {

        @Test
        void theLargestValueTakesTheFirstPlace() {
            CompiledExpression cities = TestCatalogExpressions.compile(THREE_CITIES);
            TupleList three = tuplesOf(cities);
            Evaluator evaluator = cities.evaluator();
            List<Member> members = three.slice(0);

            MemberSortResult sorted = (MemberSortResult) sortedBy(evaluator, three, 30.0, 40.0, 50.0);

            assertThat(sorted.values).containsExactly(50.0, 40.0, 30.0);
            assertThat(members.stream().map(sorted::rankOf)).containsExactly(3, 2, 1);
        }
    }

    @Nested
    class WhenOneKeyGivesAnExceptionInsteadOfAValue {

        @Test
        void theSortedSetHandsThatExceptionBackAsItsAnswer() {
            CompiledExpression cities = TestCatalogExpressions.compile(THREE_CITIES);
            TupleList three = tuplesOf(cities);
            Evaluator evaluator = cities.evaluator();
            RuntimeException refused = new IllegalStateException("the key of the second city cannot be worked out");

            assertThat(sortedBy(evaluator, three, 30.0, refused, 50.0)).isSameAs(refused);
        }

        @Test
        void whoeverReadsThatAnswerHandsItOnWithItsOwnMessage() {
            RuntimeException refused = new IllegalStateException("the key of the second city cannot be worked out");

            assertThatThrownBy(() -> SortResult.of(refused)).isSameAs(refused);
        }
    }

    private static Object sortedBy(Evaluator evaluator, TupleList elements, Object... keys) {
        TupleListCalc elementsCalc = mock(TupleListCalc.class);
        when(elementsCalc.evaluate(evaluator)).thenReturn(elements);
        @SuppressWarnings("unchecked")
        Calc<Object> keyCalc = mock(Calc.class);
        when(keyCalc.evaluate(evaluator)).thenReturn(keys[0], Arrays.copyOfRange(keys, 1, keys.length));
        return new SortedListCalc(NumericType.INSTANCE, elementsCalc, keyCalc).evaluate(evaluator);
    }

    private static TupleList tuplesOf(CompiledExpression expression) {
        return TupleCollections.materialize((TupleIterable) expression.evaluate(), true);
    }
}
