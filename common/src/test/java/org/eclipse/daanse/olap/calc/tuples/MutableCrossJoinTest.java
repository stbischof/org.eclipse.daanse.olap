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
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.good;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.tuple;
import static org.eclipse.daanse.olap.calc.tuples.TupleFixtures.year;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.ExecutionMetadata;
import org.eclipse.daanse.olap.api.execution.QueryCanceledException;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.DelegatingTupleList;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.exceptions.ResourceLimitExceededException;
import org.eclipse.daanse.olap.testkit.core.ExecutionChainBuilder;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeExecutionChain;
import org.junit.jupiter.api.Test;

/**
 * The cross join of two tuple lists runs the first list on the outside, stops at the result limit of
 * the running query and lets that query cancel it while it is building.
 */
class MutableCrossJoinTest {

    private static TupleList cities(String... names) {
        List<Member> members = new ArrayList<>();
        for (String name : names) {
            members.add(city(name));
        }
        return new UnaryTupleList(members);
    }

    private static TupleList years(String... names) {
        List<Member> members = new ArrayList<>();
        for (String name : names) {
            members.add(year(name));
        }
        return new UnaryTupleList(members);
    }

    /** As many rows of the given arity as asked for, without holding a member per place. */
    private static TupleList asWideAndLongAs(int rows, int arity) {
        List<Member> row = Collections.nCopies(arity, good("X"));
        return new DelegatingTupleList(arity, new AbstractList<>() {

            @Override
            public List<Member> get(int index) {
                return row;
            }

            @Override
            public int size() {
                return rows;
            }
        });
    }

    private static <T> T whileAQueryRuns(ExecutionChainBuilder builder, Supplier<T> body) {
        FakeExecutionChain chain = builder.buildChain();
        ExecutionContext scope = ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty());
        scope.setExecution(chain.execution());
        AtomicReference<T> result = new AtomicReference<>();
        ExecutionContext.where(scope, () -> result.set(body.get()));
        return result.get();
    }

    private static ExecutionChainBuilder aQueryWithoutALimit() {
        return Fake.evaluator().config("resultLimit", 0).config("checkCancelOrTimeoutInterval", 0);
    }

    @Test
    void theFirstListRunsOnTheOutside() {
        TupleList joined = whileAQueryRuns(aQueryWithoutALimit(),
                () -> TupleCollections.mutableCrossJoin(cities("A", "B"), years("2024", "2025", "2026")));

        assertThat(joined.getArity()).isEqualTo(2);
        assertThat(joined).hasSize(6);
        assertThat(joined).containsExactly(tuple(city("A"), year("2024")), tuple(city("A"), year("2025")),
                tuple(city("A"), year("2026")), tuple(city("B"), year("2024")), tuple(city("B"), year("2025")),
                tuple(city("B"), year("2026")));
    }

    @Test
    void anEmptyArgumentGivesAnEmptyListOfTheArityTheJoinWouldHaveHad() {
        TupleList joined = whileAQueryRuns(aQueryWithoutALimit(),
                () -> TupleCollections.mutableCrossJoin(cities("A", "B"), cities()));

        assertThat(joined).isEmpty();
        assertThat(joined.getArity()).isEqualTo(2);
    }

    @Test
    void theJoinedListCanBeChangedWithoutTouchingItsSources() {
        TupleList left = cities("A", "B");
        TupleList joined = whileAQueryRuns(aQueryWithoutALimit(),
                () -> TupleCollections.mutableCrossJoin(left, years("2024")));

        joined.remove(0);

        assertThat(joined).hasSize(1);
        assertThat(left).hasSize(2);
    }

    @Test
    void aJoinOverTheResultLimitOfTheQueryFailsNamingTheLimit() {
        assertThatThrownBy(() -> whileAQueryRuns(
                Fake.evaluator().config("resultLimit", 5).config("checkCancelOrTimeoutInterval", 0),
                () -> TupleCollections.mutableCrossJoin(cities("A", "B"), years("2024", "2025", "2026"))))
                .isInstanceOf(ResourceLimitExceededException.class)
                .hasMessageContaining("result (6)").hasMessageContaining("exceeded limit (5)");
    }

    @Test
    void aQueryThatWasCancelledStopsTheJoinWhileItIsBuilding() {
        assertThatThrownBy(() -> whileAQueryRuns(
                Fake.evaluator().config("resultLimit", 0).config("checkCancelOrTimeoutInterval", 1).cancelled(),
                () -> TupleCollections.mutableCrossJoin(cities("A", "B"), years("2024", "2025", "2026"))))
                .isInstanceOf(QueryCanceledException.class);
    }

    @Test
    void aJoinWhoseTuplesNeedMorePlacesThanAnArrayCanHoldFailsNamingTheLimit() {
        assertThatThrownBy(() -> whileAQueryRuns(aQueryWithoutALimit(),
                () -> TupleCollections.mutableCrossJoin(asWideAndLongAs(2000, 1000), asWideAndLongAs(1000, 1000))))
                .isInstanceOf(ResourceLimitExceededException.class);
    }

    @Test
    void aJoinOfMoreTuplesThanAnIndexCanCountFailsNamingTheLimit() {
        assertThatThrownBy(() -> whileAQueryRuns(aQueryWithoutALimit(),
                () -> TupleCollections.mutableCrossJoin(asWideAndLongAs(50000, 1), asWideAndLongAs(50000, 1))))
                .isInstanceOf(ResourceLimitExceededException.class)
                .hasMessageContaining("Size of CrossJoin result").hasMessageContaining("exceeded limit");
    }
}
