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
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.tuple;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.year;

import java.util.List;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.calc.tuples.TupleFixtures.Kind;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A slice runs down one column: it has one member per row of its list, not one per column of a
 * tuple, and it refuses a column the list does not have.
 */
class TupleListSliceTest {

    private static final int COLUMN_THAT_DOES_NOT_EXIST = 5;

    static Stream<Kind> pairKinds() {
        return TupleFixtures.kindsOfArity(2);
    }

    static Stream<Kind> singleKinds() {
        return TupleFixtures.kindsOfArity(1);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void aSliceOfASingleRowHasOneMemberNotOnePerColumn(Kind kind) {
        TupleList oneRow = kind.filled(2, List.of(tuple(city("A"), year("2024"))));

        assertThat(oneRow.slice(0)).containsExactly(city("A"));
        assertThat(oneRow.slice(1)).containsExactly(year("2024"));
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void aSliceHasOneMemberPerRowOfItsList(Kind kind) {
        TupleList list = kind.filled(2,
                List.of(tuple(city("A"), year("2024")), tuple(city("B"), year("2025")),
                        tuple(city("C"), year("2026"))));

        assertThat(list.slice(0)).containsExactly(city("A"), city("B"), city("C"));
        assertThat(list.slice(1)).containsExactly(year("2024"), year("2025"), year("2026"));
    }

    @ParameterizedTest
    @MethodSource("singleKinds")
    void writingToTheSliceOfAOneColumnListReplacesTheTuple(Kind kind) {
        TupleList list = kind.filled(1, List.of(tuple(city("A")), tuple(city("B")), tuple(city("C"))));

        list.slice(0).set(1, city("D"));

        assertThat(list.get(1)).containsExactly(city("D"));
        assertThat(list.slice(0)).containsExactly(city("A"), city("D"), city("C"));
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void aColumnTheTuplesDoNotHaveIsRefused(Kind kind) {
        TupleList list = kind.filled(2, List.of(tuple(city("A"), year("2024"))));

        assertThatThrownBy(() -> list.slice(COLUMN_THAT_DOES_NOT_EXIST))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> list.slice(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @MethodSource("singleKinds")
    void theOneColumnListRefusesASecondColumn(Kind kind) {
        TupleList list = kind.filled(1, List.of(tuple(city("A"))));

        assertThatThrownBy(() -> list.slice(1)).isInstanceOf(IllegalArgumentException.class);
    }
}
