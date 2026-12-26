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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.function.iteration;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.concurrent.atomic.AtomicInteger;

import java.util.Optional;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.execution.ExecutionMetadata;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * With a check interval of 1, the iterated crossjoin asks its execution for cancellation and time once
 * for every element of its first set, and still hands out every tuple.
 */
class CancellationChecksPerElementTest {

    @Test
    void theIteratedCrossJoinChecksOncePerElementOfItsFirstSet() {
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("A", d -> d.hierarchy(h -> h.level("A")))
                .dimension("B", d -> d.hierarchy(h -> h.level("B")))
                .measure("Amount")).build(), store -> {
                    for (int a = 1; a <= 8; a++) {
                        for (int b = 1; b <= 3; b++) {
                            store.fact("Sales").at("A", "a" + a).at("B", "b" + b).value("Amount", 1).add();
                        }
                    }
                }).config("checkCancelOrTimeoutInterval", 1)) {
            Connection connection = world.connection();
            Query query = connection.parseQuery(
                    "SELECT CrossJoin([A].[A].[A].Members, [B].[B].[B].Members) ON 0 FROM [Sales]");
            query.resolve();
            Calc<?> calc = query.compileExpression(query.getAxes()[0].getSet(), false, ResultStyle.ITERABLE);
            Evaluator evaluator = connection.getContext().createEvaluator(query.getStatement());
            // a subclass, not a Mockito spy: the context asContext() hands out is built in the constructor and
            // points at the object itself, so a spy would see none of the checks the calc makes through it
            AtomicInteger checks = new AtomicInteger();
            ExecutionImpl execution = new ExecutionImpl(query.getStatement(), Optional.empty()) {
                @Override
                public synchronized void checkCancelOrTimeout() {
                    checks.incrementAndGet();
                    super.checkCancelOrTimeout();
                }
            };

            int tuples = ExecutionContext.where(execution.asContext(), () -> {
                TupleCursor cursor = ((TupleIterable) calc.evaluate(evaluator)).tupleCursor();
                int count = 0;
                while (cursor.forward()) {
                    count++;
                }
                return count;
            });

            assertThat(tuples).isEqualTo(24);
            // once per element of the first set (CrossJoinIterCalc); what else runs under this execution may
            // check as well, so the count is a lower bound
            assertThat(checks).hasValueGreaterThanOrEqualTo(8);
        }
    }

    /**
     * The mutable crossjoin of two lists checks once for every element of the first list and once for every
     * tuple it makes ({@code TupleCollections.mutableCrossJoin}): 8 + 24 for 8 by 3. The crossjoin calc that
     * serves a MUTABLE_LIST builds its list in plain loops without a check.
     */
    @Test
    void theMutableCrossJoinChecksOncePerElementOfTheFirstListAndOncePerTuple() {
        try (World world = eightByThree()) {
            Connection connection = world.connection();
            Query query = connection.parseQuery("SELECT FROM [Sales]");
            query.resolve();
            Evaluator evaluator = connection.getContext().createEvaluator(query.getStatement());
            TupleList a = listOf(query, "[A].[A].[A].Members", evaluator);
            TupleList b = listOf(query, "[B].[B].[B].Members", evaluator);
            AtomicInteger checks = new AtomicInteger();
            ExecutionImpl execution = counting(query, checks);

            TupleList joined = ExecutionContext.where(execution.asContext(), () -> TupleCollections.mutableCrossJoin(a, b));

            assertThat(joined.size()).isEqualTo(24);
            assertThat(checks).hasValue(8 + 24);
        }
    }

    /**
     * Above crossJoinOptimizerSize a NON EMPTY crossjoin first reduces each of its lists to the members with data,
     * and checks once for every member it looks at: 8 of A and 3 of B more than the same run without NON EMPTY.
     * The reduction asks the execution of the statement, so the counting execution is started on it.
     */
    @Test
    void theNonEmptyReductionChecksOncePerMemberItLooksAt() {
        try (World world = eightByThree().config("crossJoinOptimizerSize", 0)) {
            int[] plain = run(world, false);
            int[] reduced = run(world, true);

            assertThat(plain[0]).isEqualTo(24);
            assertThat(reduced[0]).isEqualTo(24);
            assertThat(reduced[1] - plain[1]).as("checks of the NON EMPTY reduction").isGreaterThanOrEqualTo(8 + 3);
        }
    }

    private static World eightByThree() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("A", d -> d.hierarchy(h -> h.level("A")))
                .dimension("B", d -> d.hierarchy(h -> h.level("B")))
                .measure("Amount")).build(), store -> {
                    for (int a = 1; a <= 8; a++) {
                        for (int b = 1; b <= 3; b++) {
                            store.fact("Sales").at("A", "a" + a).at("B", "b" + b).value("Amount", 1).add();
                        }
                    }
                }).config("checkCancelOrTimeoutInterval", 1);
    }

    private static TupleList listOf(Query query, String set, Evaluator evaluator) {
        Calc<?> calc = query.compileExpression(
                query.createValidator().validate(query.getConnection().parseExpression(set), false), false,
                ResultStyle.LIST);
        return ExecutionContext.where(ExecutionContext.root(Optional.empty(),
                ExecutionMetadata.empty()), () -> (TupleList) calc.evaluate(evaluator));
    }

    private static ExecutionImpl counting(Query query, AtomicInteger checks) {
        return new ExecutionImpl(query.getStatement(), Optional.empty()) {
            @Override
            public synchronized void checkCancelOrTimeout() {
                checks.incrementAndGet();
                super.checkCancelOrTimeout();
            }
        };
    }

    /** The crossjoin of A and B as a mutable list, with or without NON EMPTY: {tuples, checks}. */
    private static int[] run(World world, boolean nonEmpty) {
        Connection connection = world.connection();
        Query query = connection.parseQuery("SELECT CrossJoin([A].[A].[A].Members, [B].[B].[B].Members) ON 0 FROM [Sales]");
        query.resolve();
        Calc<?> calc = query.compileExpression(query.getAxes()[0].getSet(), false, ResultStyle.MUTABLE_LIST);
        Evaluator evaluator = connection.getContext().createEvaluator(query.getStatement());
        evaluator.setNonEmpty(nonEmpty);
        AtomicInteger checks = new AtomicInteger();
        ExecutionImpl execution = counting(query, checks);
        query.getStatement().start(execution);
        try {
            int tuples = ExecutionContext.where(execution.asContext(), () -> ((TupleList) calc.evaluate(evaluator)).size());
            return new int[] { tuples, checks.get() };
        } finally {
            query.getStatement().end(execution);
        }
    }
}
