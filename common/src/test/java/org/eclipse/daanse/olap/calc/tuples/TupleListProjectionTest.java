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
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.good;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.tuple;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.year;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.DelegatingTupleList;
import org.eclipse.daanse.olap.calc.tuples.TupleFixtures.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A projection onto chosen columns is a tuple list in its own right: as many rows as its source, the
 * chosen columns in the chosen order, and writes that land in the column they were meant for.
 */
class TupleListProjectionTest {

    private static final int[] LAST_AND_FIRST = { 2, 0 };

    static Stream<Kind> tripleKinds() {
        return TupleFixtures.kindsOfArity(3);
    }

    private static TupleList twoTriples(Kind kind) {
        return kind.filled(3, List.of(tuple(city("A"), year("2024"), good("X")),
                tuple(city("B"), year("2025"), good("Y"))));
    }

    private static TupleList overAForeignListOfLists() {
        List<List<Member>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(tuple(city("A"), year("2024"), good("X"))));
        rows.add(new ArrayList<>(tuple(city("B"), year("2025"), good("Y"))));
        return new DelegatingTupleList(3, rows);
    }

    @ParameterizedTest
    @MethodSource("tripleKinds")
    void theProjectionHasAsManyRowsAsItsSourceAndTheArityOfTheChosenColumns(Kind kind) {
        TupleList projection = twoTriples(kind).project(LAST_AND_FIRST);

        assertThat(projection).hasSize(2);
        assertThat(projection.getArity()).isEqualTo(2);
        assertThat(projection).containsExactly(tuple(good("X"), city("A")), tuple(good("Y"), city("B")));
    }

    @ParameterizedTest
    @MethodSource("tripleKinds")
    void theColumnsOfTheProjectionAreTheChosenSourceColumnsInTheChosenOrder(Kind kind) {
        TupleList projection = twoTriples(kind).project(LAST_AND_FIRST);

        assertThat(projection.get(0)).containsExactly(good("X"), city("A"));
        assertThat(projection.get(1)).containsExactly(good("Y"), city("B"));
        assertThat(projection.slice(0)).containsExactly(good("X"), good("Y"));
        assertThat(projection.slice(1)).containsExactly(city("A"), city("B"));
    }

    @ParameterizedTest
    @MethodSource("tripleKinds")
    void aProjectionOntoOneColumnIsAOneColumnList(Kind kind) {
        TupleList projection = twoTriples(kind).project(new int[] { 1 });

        assertThat(projection.getArity()).isEqualTo(1);
        assertThat(projection.slice(0)).containsExactly(year("2024"), year("2025"));
    }

    @ParameterizedTest
    @MethodSource("tripleKinds")
    void writingAMemberOfAProjectedTupleWritesIntoItsSourceColumn(Kind kind) {
        TupleList source = twoTriples(kind);
        TupleList projection = source.project(LAST_AND_FIRST);

        projection.get(0).set(1, city("C"));

        assertThat(projection.get(0)).containsExactly(good("X"), city("C"));
        assertThat(source.get(0)).containsExactly(city("C"), year("2024"), good("X"));
    }

    @Test
    void theProjectionOverAForeignListOfListsWritesIntoItsSourceColumn() {
        TupleList source = overAForeignListOfLists();
        TupleList projection = source.project(LAST_AND_FIRST);

        projection.get(1).set(1, city("C"));

        assertThat(source.get(1)).containsExactly(city("C"), year("2025"), good("Y"));
    }
}
