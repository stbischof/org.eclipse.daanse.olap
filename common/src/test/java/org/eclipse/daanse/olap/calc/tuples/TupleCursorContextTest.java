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
package org.eclipse.daanse.olap.calc.tuples;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.city;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.cityYearPairs;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.good;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.year;

import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeEvaluator;
import org.junit.jupiter.api.Test;

/**
 * A cursor standing on a tuple puts exactly that tuple's members into the evaluator and writes only
 * that tuple's places when it copies itself into an array.
 */
class TupleCursorContextTest {

    private static TupleCursor standingOnTheSecondPair() {
        TupleCursor cursor = new ReplayingCursor(cityYearPairs("A", "B"));
        cursor.forward();
        cursor.forward();
        return cursor;
    }

    @Test
    void settingTheContextPutsEveryMemberOfTheTupleIntoTheEvaluator() {
        FakeEvaluator evaluator = Fake.evaluator().context(city("A"), year("2025")).build();

        standingOnTheSecondPair().setContext(evaluator);

        assertThat(evaluator.getContext(TupleFixtures.GEO)).isEqualTo(city("B"));
        assertThat(evaluator.getContext(TupleFixtures.TIME)).isEqualTo(year("2024"));
        assertThat(evaluator.calls()).hasSize(1);
    }

    @Test
    void settingTheContextLeavesAHierarchyTheTupleDoesNotMentionAlone() {
        FakeEvaluator evaluator = Fake.evaluator().context(good("X")).build();

        standingOnTheSecondPair().setContext(evaluator);

        assertThat(evaluator.getContext(TupleFixtures.GOODS)).isEqualTo(good("X"));
    }

    @Test
    void theCursorHandsOutTheMemberOfEachColumn() {
        TupleCursor cursor = standingOnTheSecondPair();

        assertThat(cursor.member(0)).isEqualTo(city("B"));
        assertThat(cursor.member(1)).isEqualTo(year("2024"));
        assertThat(cursor.getArity()).isEqualTo(2);
    }

    @Test
    void copyingTheTupleIntoAnArrayFromAnOffsetWritesOnlyItsOwnPlaces() {
        Member[] target = { good("X"), good("Y"), good("Z"), good("X") };

        standingOnTheSecondPair().currentToArray(target, 2);

        assertThat(target).containsExactly(good("X"), good("Y"), city("B"), year("2024"));
    }

    @Test
    void copyingTheTupleInAtTheFrontHasTheSameEffectAsHandingItAnArray() {
        Member[] target = { good("X"), good("Y"), good("Z"), good("X") };
        Member[] byToArray = { good("X"), good("Y"), good("Z"), good("X") };

        standingOnTheSecondPair().currentToArray(target, 0);
        standingOnTheSecondPair().current().toArray(byToArray);

        assertThat(target).containsExactly(city("B"), year("2024"), null, good("X")).isEqualTo(byToArray);
    }
}
