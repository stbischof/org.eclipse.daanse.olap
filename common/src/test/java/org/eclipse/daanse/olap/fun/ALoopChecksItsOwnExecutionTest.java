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
 */
package org.eclipse.daanse.olap.fun;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.olap.api.ContextConfig;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.monitor.EventBus;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.exceptions.QueryCanceledException;
import org.eclipse.daanse.olap.execution.AbstractStatement;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.fun.sort.Sorter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A loop of a function checks the execution it runs in, not the one its statement runs now. A second execute lets the
 * first execution go and runs its own: the loops of the first read the statement's current
 * execution and stopped when the second was cancelled, and went on when their own was.
 */
class ALoopChecksItsOwnExecutionTest {

    private Evaluator evaluator;
    private AbstractStatement statement;
    private Calc<Object> exp;
    private DoubleCalc doubleExp;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        statement = statement();
        evaluator = mock(Evaluator.class);
        Query query = mock(Query.class);
        lenient().when(evaluator.getQuery()).thenReturn(query);
        lenient().when(query.getStatement()).thenReturn(statement);
        exp = mock(Calc.class);
        lenient().when(exp.getType()).thenReturn(NumericType.INSTANCE);
        lenient().when(exp.evaluate(evaluator)).thenReturn(1.0, 2.0, 3.0, 4.0);
        doubleExp = mock(DoubleCalc.class);
        lenient().when(doubleExp.getType()).thenReturn(NumericType.INSTANCE);
        lenient().when(doubleExp.evaluate(evaluator)).thenReturn(1.0, 2.0);
    }

    /** A statement whose context checks for a cancel on every iteration. */
    private static AbstractStatement statement() {
        AbstractStatement statement = mock(AbstractStatement.class);
        Connection connection = mock(Connection.class);
        Context<?> context = mock(Context.class);
        ContextConfig config = mock(ContextConfig.class);
        lenient().when(statement.getDaanseConnection()).thenReturn(connection);
        lenient().doReturn(context).when(connection).getContext();
        lenient().when(context.getName()).thenReturn("test");
        lenient().when(context.getMonitor()).thenReturn(mock(EventBus.class));
        lenient().when(context.getConfig()).thenReturn(config);
        lenient().when(config.checkCancelOrTimeoutInterval()).thenReturn(1);
        return statement;
    }

    private ExecutionImpl started() {
        ExecutionImpl execution = new ExecutionImpl(statement, Optional.empty());
        execution.start();
        return execution;
    }

    private static TupleList tuples(int count) {
        List<Member> members = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            members.add(mock(Member.class));
        }
        return new UnaryTupleList(members);
    }

    /** The loops of the functions that check for a cancel, each over a small set. */
    private Map<String, Runnable> loops() {
        return Map.of(
                "evaluateSet", () -> SetAggregates.sumDouble(evaluator, tuples(2), exp),
                "evaluatePairs", () -> SetAggregates.covariance(evaluator, tuples(2), exp, exp, false),
                "evaluateSet of several", () -> SetAggregates.evaluateSet(evaluator, tuples(2), new DoubleCalc[] { doubleExp }),
                "iterableToList", () -> Sorter.sortTuples(evaluator, tuples(1), null, List.of(), 1));
    }

    @Test
    void aLoopGoesOnWhenTheExecutionItsStatementRunsNowIsCancelled() {
        ExecutionImpl own = started();
        ExecutionImpl now = started();
        now.cancel();
        when(statement.getCurrentExecution()).thenReturn(now);

        loops().forEach((name, loop) -> assertThatCode(() -> ExecutionContext.where(own.asContext(), loop))
                .as(name).doesNotThrowAnyException());
    }

    @Test
    void aLoopStopsWhenItsOwnExecutionIsCancelled() {
        ExecutionImpl own = started();
        ExecutionImpl now = started();
        own.cancel();
        when(statement.getCurrentExecution()).thenReturn(now);

        loops().forEach((name, loop) -> assertThatThrownBy(() -> ExecutionContext.where(own.asContext(), loop))
                .as(name).isInstanceOf(QueryCanceledException.class));
    }
}
