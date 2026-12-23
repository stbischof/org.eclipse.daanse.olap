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
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.tuple;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.year;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.ArrayTupleList;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.DelegatingTupleList;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.junit.jupiter.api.Test;

/**
 * The place tuple lists are made and converted: which kind an arity gets, which lists refuse to be
 * written to, what an old-style list becomes, and what is left of tuples that can be walked once.
 */
class TupleCollectionsFactoryTest {

    @Test
    void theArityDecidesWhichKindOfListIsMade() {
        assertThat(TupleCollections.createList(0)).isInstanceOf(DelegatingTupleList.class);
        assertThat(TupleCollections.createList(1)).isInstanceOf(UnaryTupleList.class);
        assertThat(TupleCollections.createList(2)).isInstanceOf(ArrayTupleList.class);
        assertThat(TupleCollections.createList(3, 8)).isInstanceOf(ArrayTupleList.class);
        assertThat(TupleCollections.createList(3, 8).getArity()).isEqualTo(3);
    }

    @Test
    void anEmptyListOfAnArityIsEmptyAndRefusesToBeWrittenTo() {
        TupleList empty = TupleCollections.emptyList(2);

        assertThat(empty).isEmpty();
        assertThat(empty.getArity()).isEqualTo(2);
        assertThatThrownBy(() -> empty.add(tuple(city("A"), year("2024"))))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void anEmptyOneColumnListRefusesToBeWrittenTo() {
        TupleList empty = TupleCollections.emptyList(1);

        assertThat(empty).isEmpty();
        assertThatThrownBy(() -> empty.add(tuple(city("A")))).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void theUnmodifiableViewShowsTheTuplesButRefusesToBeWrittenTo() {
        TupleList pairs = TupleFixtures.ARRAY.filled(2, cityYearPairs("A", "B"));

        TupleList view = TupleCollections.unmodifiableList(pairs);

        assertThat(view).hasSize(2);
        assertThat(view.get(0)).containsExactly(city("A"), year("2024"));
        assertThatThrownBy(() -> view.add(tuple(city("C"), year("2024"))))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void theUnmodifiableViewOfAOneColumnListRefusesToBeWrittenTo() {
        TupleList view = TupleCollections.unmodifiableList(new UnaryTupleList(new ArrayList<>(List.of(city("A")))));

        assertThat(view).hasSize(1);
        assertThatThrownBy(() -> view.add(tuple(city("B")))).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void aListOfMembersBecomesAOneColumnTupleList() {
        TupleList list = TupleCollections.asTupleList(new ArrayList<>(List.of(city("A"), city("B"))));

        assertThat(list.getArity()).isEqualTo(1);
        assertThat(list.slice(0)).containsExactly(city("A"), city("B"));
    }

    @Test
    void aListOfMemberArraysBecomesAListOfThatArity() {
        List<Member[]> rows = new ArrayList<>();
        rows.add(new Member[] { city("A"), year("2024") });
        rows.add(new Member[] { city("B"), year("2025") });

        TupleList list = TupleCollections.asTupleList(rows);

        assertThat(list.getArity()).isEqualTo(2);
        assertThat(list).hasSize(2);
        assertThat(list.get(1)).containsExactly(city("B"), year("2025"));
    }

    @Test
    void anEmptyOldStyleListBecomesTheEmptyOneColumnList() {
        TupleList list = TupleCollections.asTupleList(new ArrayList<>());

        assertThat(list).isEmpty();
        assertThat(list.getArity()).isEqualTo(1);
    }

    @Test
    void aListThatIsAlreadyATupleListIsHandedBackUnchanged() {
        TupleList pairs = TupleFixtures.LIST.filled(2, cityYearPairs("A", "B"));

        assertThat(TupleCollections.asTupleList(pairs)).isSameAs(pairs);
        assertThat(TupleCollections.materialize(pairs, true)).isSameAs(pairs);
        assertThat(TupleCollections.materialize(pairs, false)).isSameAs(pairs);
    }

    @Test
    void materialisingAtOnceCopiesEveryTupleIntoAListOfItsOwn() {
        TupleList list = TupleCollections.materialize(new OnceOnlyTupleIterable(cityYearPairs("A", "B", "C")), true);

        assertThat(list).hasSize(3);
        assertThat(list.getArity()).isEqualTo(2);
        assertThat(list.get(2)).containsExactly(city("C"), year("2024"));
    }

    @Test
    void aListThatMaterialisesLaterWalksItsSourceAgainAndHoldsEveryTuple() {
        WalkableTupleIterable source = new WalkableTupleIterable(cityYearPairs("A", "B", "C"));
        TupleList list = TupleCollections.materialize(source, false);

        list.tupleIterator().next();

        assertThat(list).hasSize(3);
        assertThat(list.get(0)).containsExactly(city("A"), year("2024"));
        assertThat(source.walks()).isEqualTo(2);
    }
}
