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
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.tuple;

import java.util.List;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.tuples.TupleFixtures.Kind;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A tuple whose second column is the null member survives being stored and read back, because an
 * unrelated dimension puts exactly such a tuple into a list.
 */
class TupleListNullMemberTest {

    static Stream<Kind> pairKinds() {
        return TupleFixtures.kindsOfArity(2);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void aTupleWithANullMemberIsReadBackUnchanged(Kind kind) {
        TupleList list = kind.emptyOfArity(2);

        list.add(tuple(city("A"), null));

        assertThat(list.get(0)).containsExactly(city("A"), null);
        assertThat(list.get(0, 0)).isEqualTo(city("A"));
        assertThat(list.get(1, 0)).isNull();
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void theIteratorHandsOutATupleWithANullMember(Kind kind) {
        TupleList list = kind.emptyOfArity(2);
        list.add(tuple(city("A"), null));

        List<Member> first = list.tupleIterator().next();

        assertThat(first).containsExactly(city("A"), null);
    }

    @ParameterizedTest
    @MethodSource("pairKinds")
    void aSliceOverTheColumnOfNullMembersYieldsOneNullPerRow(Kind kind) {
        TupleList list = kind.emptyOfArity(2);
        list.add(tuple(city("A"), null));
        list.add(tuple(city("B"), null));

        assertThat(list.slice(1)).containsExactly(null, null);
        assertThat(list.slice(0)).containsExactly(city("A"), city("B"));
    }
}
