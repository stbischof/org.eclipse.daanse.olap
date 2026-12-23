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

import java.util.List;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.tuples.TupleFixtures.Kind;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A copy of a tuple list holds the same tuples in storage of its own, so that whoever changes the
 * copy leaves the list it came from alone.
 */
class TupleListCopyTest {

    static Stream<Kind> pairKinds() {
        return TupleFixtures.kindsOfArity(2);
    }

    static Stream<Kind> singleKinds() {
        return TupleFixtures.kindsOfArity(1);
    }

    private static TupleList threeCities(Kind kind) {
        return kind.filled(1, List.of(tuple(city("A")), tuple(city("B")), tuple(city("C"))));
    }

    @ParameterizedTest
    @MethodSource("singleKinds")
    void aFullCopyHoldsTheSameTuplesAndSurvivesAChangeToTheOriginal(Kind kind) {
        TupleList list = threeCities(kind);

        TupleList copy = list.copyList(-1);

        assertThat(copy).hasSize(3).isNotSameAs(list);
        assertThat(copy.get(1)).containsExactly(city("B"));

        list.set(1, tuple(city("D")));

        assertThat(copy.get(1)).containsExactly(city("B"));
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void changingAFullCopyLeavesTheListItCameFromAlone(Kind kind) {
        TupleList list = kind.filled(2, cityYearPairs("A", "B", "C"));

        TupleList copy = list.copyList(-1);
        copy.remove(0);

        assertThat(copy).hasSize(2);
        assertThat(list).hasSize(3);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void aCopyAskedForRoomOnlyStartsEmptyWithTheSameArity(Kind kind) {
        TupleList list = kind.filled(2, cityYearPairs("A", "B", "C"));

        TupleList room = list.copyList(8);

        assertThat(room).isEmpty();
        assertThat(room.getArity()).isEqualTo(2);
    }

    @ParameterizedTest
    @MethodSource("singleKinds")
    void aTupleOfAFixedListStandsStillWhenTheListMoves(Kind kind) {
        TupleList list = threeCities(kind);
        TupleList fixed = list.fix();

        List<Member> stood = fixed.get(0);
        list.set(0, tuple(city("D")));
        list.remove(1);

        assertThat(stood).containsExactly(city("A"));
    }
}
