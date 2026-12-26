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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.common.QueryTimingImpl;
import org.eclipse.daanse.olap.exceptions.ResultStyleException;
import org.eclipse.daanse.olap.function.def.set.filter.BaseIterFilterCalc;
import org.eclipse.daanse.olap.function.def.set.filter.BaseListFilterCalc;
import java.util.Optional;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.ExecutionMetadata;
import org.eclipse.daanse.olap.function.def.set.filter.FilterFunDef;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.function.eval.CalcAssertions;
import org.junit.jupiter.api.Test;

/**
 * Filter compiled for each result style the caller may ask for: every variant hands out the same set, also
 * on a second pass, and a style it cannot serve is refused with a message.
 */
class FilterInEveryResultStyleTest {

    static final String FILTER = "Filter([H].[H].[p].Children, [Measures].[Amount] > 1)";

    static World shop() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("H", d -> d.hierarchy(h -> h.level("Parent").level("Child"))).measure("Amount")).build(),
                store -> store.fact("Sales").at("H", "p", "c1").value("Amount", 1).add()
                        .fact("Sales").at("H", "p", "c2").value("Amount", 2).add()
                        .fact("Sales").at("H", "p", "c3").value("Amount", 3).add());
    }

    @Test
    void everyStyleHandsOutTheSameTwoMembersTwice() {
        try (World world = shop()) {
            Connection connection = world.connection();
            for (ResultStyle style : new ResultStyle[] { ResultStyle.ITERABLE, ResultStyle.LIST, ResultStyle.MUTABLE_LIST }) {
                var calc = CalcAssertions.assertThatSetExpr(connection, "Sales", FILTER, style);
                calc.satisfiesRequestedStyle();
                if (style == ResultStyle.ITERABLE) {
                    assertThat(calc.calc()).isInstanceOf(BaseIterFilterCalc.class);
                } else {
                    assertThat(calc.calc()).isInstanceOf(BaseListFilterCalc.class);
                    calc.producesListOfSize(2).producesListOfSize(2);
                }
            }
            CalcAssertions.assertThatSetExpr(connection, "Sales", FILTER, ResultStyle.MUTABLE_LIST)
                    .producesIndependentMutableList();
        }
    }

    @Test
    void aStyleFilterCannotServeIsRefusedWithAMessage() {
        try (World world = shop()) {
            Query query = world.connection().parseQuery("SELECT " + FILTER + " ON 0 FROM [Sales]");
            query.resolve();

            assertThatThrownBy(() -> query.compileExpression(query.getAxes()[0].getSet(), false, ResultStyle.VALUE))
                    .isInstanceOf(ResultStyleException.class).hasMessageContaining("VALUE");
        }
    }

    /**
     * A condition that fails while the set is walked leaves the context of the caller as it was, in every style:
     * the list and iterable calcs restore their savepoint, the lazy one walks on an evaluator of its own.
     */
    @Test
    void aFailingConditionLeavesTheContextOfTheCallerAsItWas() {
        try (World world = shop()) {
            Query query = world.connection().parseQuery("SELECT Filter([H].[H].[p].Children,"
                    + " StrToMember(\"[H].[H].[nope]\") IS NULL) ON 0 FROM [Sales]");
            query.resolve();
            Hierarchy h = query.getCube().getHierarchies().stream().filter(x -> x.getUniqueName().equals("[H].[H]"))
                    .findFirst().orElseThrow();
            for (ResultStyle style : new ResultStyle[] { ResultStyle.ITERABLE, ResultStyle.LIST, ResultStyle.MUTABLE_LIST }) {
                Calc<?> calc = query.compileExpression(query.getAxes()[0].getSet(), false, style);
                Evaluator evaluator = world.connection().getContext().createEvaluator(query.getStatement());
                Member before = evaluator.getContext(h);

                assertThatThrownBy(() -> ExecutionContext.where(
                        ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty()), () -> {
                            Object answer = calc.evaluate(evaluator);
                            if (answer instanceof TupleIterable walk) {
                                walk.forEach(tuple -> { });
                            }
                        })).as(style.name()).hasMessageContaining("nope");
                assertThat(evaluator.getContext(h)).as(style.name()).isSameAs(before);
            }
        }
    }

    /**
     * Every variant marks the start and the end of its time once each, the end also when the condition fails: the
     * query timing counts a duration only for a start that found its end, and refuses an end without a start.
     */
    @Test
    void everyStyleMeasuresItsTimeInPairs() {
        try (World world = shop()) {
            for (String condition : new String[] { "[Measures].[Amount] > 1", "StrToMember(\"[H].[H].[nope]\") IS NULL" }) {
                Query query = world.connection().parseQuery("SELECT Filter([H].[H].[p].Children, " + condition
                        + ") ON 0 FROM [Sales]");
                query.resolve();
                for (ResultStyle style : new ResultStyle[] { ResultStyle.ITERABLE, ResultStyle.LIST,
                        ResultStyle.MUTABLE_LIST }) {
                    Calc<?> calc = query.compileExpression(query.getAxes()[0].getSet(), false, style);
                    Evaluator evaluator = world.connection().getContext().createEvaluator(query.getStatement());
                    QueryTimingImpl timing =
                            (QueryTimingImpl) evaluator.getTiming();
                    timing.init(true);
                    try {
                        ExecutionContext.where(ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty()), () -> {
                            Object answer = calc.evaluate(evaluator);
                            if (answer instanceof TupleIterable walk) {
                                walk.forEach(tuple -> { });
                            }
                        });
                    } catch (RuntimeException expectedForTheFailingCondition) {
                        // the pair is what counts here
                    }
                    assertThat(timing.toString()).as(style + " with " + condition)
                            .contains(FilterFunDef.TIMING_NAME
                                    + " invoked 1 times");
                }
            }
        }
    }
}
