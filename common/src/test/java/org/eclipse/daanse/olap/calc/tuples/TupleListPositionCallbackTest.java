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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.calc.tuples.TupleFixtures.Kind;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A list that reports where it is touched names the tuple that was touched, not the place its
 * members happen to lie in.
 */
class TupleListPositionCallbackTest {

    static Stream<Kind> pairKinds() {
        return TupleFixtures.kindsOfArity(2);
    }

    static Stream<Kind> singleKinds() {
        return TupleFixtures.kindsOfArity(1);
    }

    private static List<Integer> reported(TupleList list, Consumer<TupleList> use) {
        List<Integer> positions = new ArrayList<>();
        AtomicBoolean watching = new AtomicBoolean();
        TupleList watched = list.withPositionCallback(index -> {
            if (watching.get()) {
                positions.add(index);
            }
        });
        watching.set(true);
        use.accept(watched);
        return positions;
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void readingATupleReportsItsIndex(Kind kind) {
        TupleList list = kind.filled(2, cityYearPairs("A", "B", "C"));

        List<Integer> positions = reported(list, watched -> watched.get(2));

        assertThat(positions).containsOnly(2);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void overwritingATupleReportsItsIndex(Kind kind) {
        TupleList list = kind.filled(2, cityYearPairs("A", "B", "C"));

        List<Integer> positions = reported(list, watched -> watched.set(1, tuple(city("D"), year("2025"))));

        assertThat(positions).containsOnly(1);
        assertThat(list.get(1)).containsExactly(city("D"), year("2025"));
    }

    @ParameterizedTest
    @MethodSource("singleKinds")
    void insertingIntoAOneColumnListReportsTheIndexOfTheNewTuple(Kind kind) {
        TupleList list = kind.filled(1, List.of(tuple(city("A")), tuple(city("B")), tuple(city("C"))));

        List<Integer> positions = reported(list, watched -> watched.add(1, tuple(city("D"))));

        assertThat(positions).containsOnly(1);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void insertingATupleReportsItsIndex(Kind kind) {
        TupleList list = kind.filled(2, cityYearPairs("A", "B", "C"));

        List<Integer> positions = reported(list, watched -> watched.add(1, tuple(city("D"), year("2025"))));

        assertThat(positions).containsOnly(1);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void removingATupleReportsItsIndex(Kind kind) {
        TupleList list = kind.filled(2, cityYearPairs("A", "B", "C"));

        List<Integer> positions = reported(list, watched -> watched.remove(1));

        assertThat(positions).containsOnly(1);
    }
}
