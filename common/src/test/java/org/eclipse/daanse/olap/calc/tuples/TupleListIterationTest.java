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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.city;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.cityYearPairs;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.year;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterator;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.calc.tuples.TupleFixtures.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The three ways to walk a tuple list - iterator, tuple iterator and cursor - hand out the same
 * tuples in the same order, and stopping short or removing in the middle leaves the walk in order.
 */
class TupleListIterationTest {

    static Stream<Kind> pairKinds() {
        return TupleFixtures.kindsOfArity(2);
    }

    private static TupleList threePairs(Kind kind) {
        return kind.filled(2, cityYearPairs("A", "B", "C"));
    }

    private static List<List<Member>> drain(TupleCursor cursor) {
        List<List<Member>> tuples = new ArrayList<>();
        while (cursor.forward()) {
            tuples.add(List.copyOf(cursor.current()));
        }
        return tuples;
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void theIteratorTheTupleIteratorAndTheCursorHandOutTheSameTuples(Kind kind) {
        TupleList list = threePairs(kind);

        List<List<Member>> byIterator = new ArrayList<>();
        list.iterator().forEachRemaining(tuple -> byIterator.add(List.copyOf(tuple)));
        List<List<Member>> byTupleIterator = new ArrayList<>();
        list.tupleIterator().forEachRemaining(tuple -> byTupleIterator.add(List.copyOf(tuple)));

        assertThat(byIterator).isEqualTo(cityYearPairs("A", "B", "C"));
        assertThat(byTupleIterator).isEqualTo(byIterator);
        assertThat(drain(list.tupleCursor())).isEqualTo(byIterator);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void theWalkEndsAfterTheLastTuple(Kind kind) {
        TupleIterator tuples = threePairs(kind).tupleIterator();

        tuples.next();
        tuples.next();
        tuples.next();

        assertThat(tuples.hasNext()).isFalse();
        assertThat(tuples.forward()).isFalse();
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void askingForATupleBeyondTheLastOneSaysThereIsNone(Kind kind) {
        TupleIterator tuples = threePairs(kind).tupleIterator();

        tuples.next();
        tuples.next();
        tuples.next();

        assertThatThrownBy(tuples::next).isInstanceOf(NoSuchElementException.class);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void removingBeforeTheFirstTupleWasHandedOutIsRefused(Kind kind) {
        Iterator<List<Member>> tuples = threePairs(kind).iterator();

        assertThatThrownBy(tuples::remove).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void removingTwiceWithoutAskingForTheNextTupleIsRefused(Kind kind) {
        Iterator<List<Member>> tuples = threePairs(kind).iterator();
        tuples.next();
        tuples.remove();

        assertThatThrownBy(tuples::remove).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void removingTheTupleJustHandedOutDropsItAndTheWalkGoesOn(Kind kind) {
        TupleList list = threePairs(kind);
        Iterator<List<Member>> tuples = list.iterator();

        tuples.next();
        tuples.remove();

        assertThat(list).hasSize(2);
        assertThat(tuples.next()).containsExactly(city("B"), year("2024"));
        assertThat(tuples.next()).containsExactly(city("C"), year("2024"));
        assertThat(tuples.hasNext()).isFalse();
    }

    @Test
    void theIteratorMadeFromACursorKeepsItsPlaceHoweverItIsAsked() {
        TupleIterator tuples = TupleCollections.iterator(new ReplayingCursor(cityYearPairs("A", "B", "C")));

        assertThat(tuples.hasNext()).isTrue();
        assertThat(tuples.hasNext()).isTrue();
        assertThat(tuples.next()).containsExactly(city("A"), year("2024"));
        assertThat(tuples.next()).containsExactly(city("B"), year("2024"));
        assertThat(tuples.forward()).isTrue();
        assertThat(tuples.current()).containsExactly(city("C"), year("2024"));
        assertThat(tuples.hasNext()).isFalse();
        assertThatThrownBy(tuples::next).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void theIteratorMadeFromATupleIteratorIsThatIterator() {
        TupleIterator tuples = threePairs(TupleFixtures.LIST).tupleIterator();

        assertThat(TupleCollections.iterator(tuples)).isSameAs(tuples);
    }
}
