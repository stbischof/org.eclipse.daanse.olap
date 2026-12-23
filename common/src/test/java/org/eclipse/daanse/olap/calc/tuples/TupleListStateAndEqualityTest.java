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

import java.util.List;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.ArrayTupleList;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.calc.tuples.TupleFixtures.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A tuple list reports how many tuples it holds and is equal to every other list holding the same
 * tuples, whatever spare room it keeps behind them.
 */
class TupleListStateAndEqualityTest {

    static Stream<Kind> pairKinds() {
        return TupleFixtures.kindsOfArity(2);
    }

    static Stream<Kind> singleKinds() {
        return TupleFixtures.kindsOfArity(1);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void aFreshListIsEmptyAndCountsEveryTupleAddedToIt(Kind kind) {
        TupleList list = kind.emptyOfArity(2);

        assertThat(list).isEmpty();
        assertThat(list.size()).isZero();
        assertThat(list.getArity()).isEqualTo(2);

        list.add(tuple(city("A"), year("2024")));
        list.addTuple(city("B"), year("2024"));

        assertThat(list).hasSize(2).isNotEmpty();
        assertThat(list.get(0)).containsExactly(city("A"), year("2024"));
        assertThat(list.get(1)).containsExactly(city("B"), year("2024"));
    }

    @ParameterizedTest
    @MethodSource("singleKinds")
    void aClearedListIsEmptyAgain(Kind kind) {
        TupleList list = kind.filled(1, List.of(tuple(city("A")), tuple(city("B"))));

        list.clear();

        assertThat(list).isEmpty();
        assertThat(list.size()).isZero();
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void twoListsOfTheSameKindHoldingTheSameTuplesAreEqualAndShareTheirHash(Kind kind) {
        TupleList one = kind.filled(2, cityYearPairs("A", "B"));
        TupleList other = kind.filled(2, cityYearPairs("A", "B"));

        assertThat(one).isEqualTo(other).hasSameHashCodeAs(other);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void aListIsUnequalToOneHoldingOtherTuples(Kind kind) {
        TupleList one = kind.filled(2, cityYearPairs("A", "B"));
        TupleList other = kind.filled(2, cityYearPairs("A", "C"));

        assertThat(one).isNotEqualTo(other);
    }

    @Test
    void spareRoomBehindTheLastTupleDoesNotChangeEqualityOrHash() {
        TupleList roomy = new ArrayTupleList(2, 10, 0);
        TupleList tight = new ArrayTupleList(2, 2, 0);
        cityYearPairs("A", "B").forEach(roomy::add);
        cityYearPairs("A", "B").forEach(tight::add);

        assertThat(roomy).isEqualTo(tight).hasSameHashCodeAs(tight);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void aClearedListEqualsTheEmptyListOfItsArity(Kind kind) {
        TupleList list = kind.filled(2, cityYearPairs("A", "B"));

        list.clear();

        assertThat(list).isEqualTo(TupleCollections.emptyList(2));
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void aSubListOverTheWholeListHoldsTheSameTuplesInAnotherInstance(Kind kind) {
        TupleList list = kind.filled(2, cityYearPairs("A", "B"));

        TupleList whole = list.subList(0, list.size());

        assertThat(whole).isNotSameAs(list).isEqualTo(list);
        assertThat(whole.getArity()).isEqualTo(2);
    }

    @ParameterizedTest
    @MethodSource("singleKinds")
    void aSubListShowsOnlyTheTuplesOfItsRange(Kind kind) {
        TupleList list = kind.filled(1, List.of(tuple(city("A")), tuple(city("B")), tuple(city("C"))));

        TupleList firstTwo = list.subList(0, 2);

        assertThat(firstTwo).hasSize(2);
        List<Member> onlyTuple = firstTwo.get(1);
        assertThat(onlyTuple).containsExactly(city("B"));
    }
}
