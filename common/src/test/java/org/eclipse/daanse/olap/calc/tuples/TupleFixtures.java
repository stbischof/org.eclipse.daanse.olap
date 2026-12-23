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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.ArrayTupleList;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.DelegatingTupleList;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.ListTupleList;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeHierarchy;

/**
 * The members and the four list kinds the tuple-list tests share, for example
 * {@code TupleFixtures.ARRAY.emptyOfArity(2).addTuple(city("A"), year("2024"))}.
 */
final class TupleFixtures {

    static final FakeHierarchy GEO = Fake.hierarchy("Geo").level("City").members("A", "B", "C", "D").build();
    static final FakeHierarchy TIME = Fake.hierarchy("Time").level("Year").members("2024", "2025", "2026").build();
    static final FakeHierarchy GOODS = Fake.hierarchy("Goods").level("Kind").members("X", "Y", "Z").build();

    static final Kind UNARY = new Kind("UnaryTupleList", arity -> new UnaryTupleList(new ArrayList<>()));
    static final Kind ARRAY = new Kind("ArrayTupleList", arity -> new ArrayTupleList(arity, 4, 0));
    static final Kind LIST = new Kind("ListTupleList", arity -> new ListTupleList(arity, new ArrayList<>()));
    static final Kind DELEGATING = new Kind("DelegatingTupleList",
            arity -> new DelegatingTupleList(arity, new ArrayList<>()));

    private TupleFixtures() {
    }

    /** One list kind under test, named so that a failing table row names the implementation. */
    record Kind(String name, IntFunction<TupleList> factory) {

        TupleList emptyOfArity(int arity) {
            return factory.apply(arity);
        }

        TupleList filled(int arity, List<List<Member>> tuples) {
            TupleList list = emptyOfArity(arity);
            tuples.forEach(list::add);
            return list;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Kind> kindsOfArity(int arity) {
        return arity == 1 ? Stream.of(UNARY, ARRAY, LIST, DELEGATING) : Stream.of(ARRAY, LIST, DELEGATING);
    }

    static Stream<Kind> endToEndKinds() {
        return Stream.of(ARRAY, LIST);
    }

    static Member city(String name) {
        return GEO.member(name);
    }

    static Member year(String name) {
        return TIME.member(name);
    }

    static Member good(String name) {
        return GOODS.member(name);
    }

    static List<Member> tuple(Member... members) {
        return Arrays.asList(members);
    }

    static List<List<Member>> cityYearPairs(String... cities) {
        List<List<Member>> tuples = new ArrayList<>();
        for (String name : cities) {
            tuples.add(tuple(city(name), year("2024")));
        }
        return tuples;
    }
}
