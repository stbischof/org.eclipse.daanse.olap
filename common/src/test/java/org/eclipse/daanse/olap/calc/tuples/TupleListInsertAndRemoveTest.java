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
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.tuple;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.year;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.ListTupleList;
import org.eclipse.daanse.olap.calc.tuples.TupleFixtures.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A list that stores its tuples end to end moves every later tuple by one whole tuple when one is
 * inserted or removed in the middle, instead of by one member.
 */
class TupleListInsertAndRemoveTest {

    /** Reaches the range removal that {@code subList(..).clear()} goes through inside the engine. */
    private static final class ProbingListTupleList extends ListTupleList {

        private ProbingListTupleList(int arity, List<Member> members) {
            super(arity, members);
        }

        void removeTuples(int fromIndex, int toIndex) {
            removeRange(fromIndex, toIndex);
        }
    }

    static Stream<Kind> endToEndKinds() {
        return TupleFixtures.endToEndKinds();
    }

    private static TupleList fourPairs(Kind kind) {
        return kind.filled(2, cityYearPairs("A", "B", "C", "D"));
    }

    @ParameterizedTest
    @MethodSource("endToEndKinds")
    void insertingInTheMiddleMovesEveryLaterTupleOnePlaceBack(Kind kind) {
        TupleList list = fourPairs(kind);

        list.add(1, tuple(city("D"), year("2025")));

        assertThat(list).hasSize(5);
        assertThat(list.get(0)).containsExactly(city("A"), year("2024"));
        assertThat(list.get(1)).containsExactly(city("D"), year("2025"));
        assertThat(list.get(2)).containsExactly(city("B"), year("2024"));
        assertThat(list.get(3)).containsExactly(city("C"), year("2024"));
        assertThat(list.get(4)).containsExactly(city("D"), year("2024"));
    }

    @ParameterizedTest
    @MethodSource("endToEndKinds")
    void removingFromTheMiddleMovesEveryLaterTupleOnePlaceForward(Kind kind) {
        TupleList list = fourPairs(kind);

        list.remove(1);

        assertThat(list).hasSize(3);
        assertThat(list.get(0)).containsExactly(city("A"), year("2024"));
        assertThat(list.get(1)).containsExactly(city("C"), year("2024"));
        assertThat(list.get(2)).containsExactly(city("D"), year("2024"));
    }

    @ParameterizedTest
    @MethodSource("endToEndKinds")
    void removeAndSetHandBackTheTupleThatStoodThere(Kind kind) {
        TupleList list = fourPairs(kind);

        List<Member> overwritten = list.set(0, tuple(city("D"), year("2025")));
        List<Member> removed = list.remove(1);

        assertThat(overwritten).containsExactly(city("A"), year("2024"));
        assertThat(removed).containsExactly(city("B"), year("2024"));
    }

    @ParameterizedTest
    @MethodSource("endToEndKinds")
    void overwritingATuplePutsEveryMemberOfItInItsColumn(Kind kind) {
        TupleList list = fourPairs(kind);

        list.set(2, tuple(city("D"), year("2026")));

        assertThat(list).hasSize(4);
        assertThat(list.get(2)).containsExactly(city("D"), year("2026"));
        assertThat(list.get(1)).containsExactly(city("B"), year("2024"));
        assertThat(list.get(3)).containsExactly(city("D"), year("2024"));
    }

    @ParameterizedTest
    @MethodSource("endToEndKinds")
    void addingBeyondTheInitialRoomKeepsEveryTupleAddedSoFar(Kind kind) {
        TupleList list = kind.emptyOfArity(2);

        for (int i = 0; i < 50; i++) {
            list.addTuple(city("A"), year("2024"));
        }

        assertThat(list).hasSize(50);
        assertThat(list.get(49)).containsExactly(city("A"), year("2024"));
    }

    @ParameterizedTest
    @MethodSource("endToEndKinds")
    void readingATupleOfAChangeableListGivesACopyThatLaterWritesDoNotTouch(Kind kind) {
        TupleList list = fourPairs(kind);

        List<Member> read = list.get(1);
        list.set(1, tuple(city("D"), year("2026")));

        assertThat(read).containsExactly(city("B"), year("2024"));
    }

    @Test
    void removingARangeDropsExactlyTheTuplesOfThatRange() {
        List<Member> members = new ArrayList<>();
        cityYearPairs("A", "B", "C", "D").forEach(members::addAll);
        ProbingListTupleList list = new ProbingListTupleList(2, members);

        list.removeTuples(1, 3);

        assertThat(list).hasSize(2);
        assertThat(list.get(0)).containsExactly(city("A"), year("2024"));
        assertThat(list.get(1)).containsExactly(city("D"), year("2024"));
    }
}
