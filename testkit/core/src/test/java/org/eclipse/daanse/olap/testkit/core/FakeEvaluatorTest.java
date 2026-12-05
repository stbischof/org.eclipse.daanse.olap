/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.junit.jupiter.api.Test;

class FakeEvaluatorTest {

    private final FakeCube sales = Fake.cube("Sales").measures("Amount", "Count")
            .hierarchy(Fake.hierarchy("Geo").withAll().level("City").members("A", "B"))
            .build();
    private final FakeHierarchy geo = sales.hierarchy("Geo");
    private final FakeMember a = geo.member("A");
    private final FakeMember b = geo.member("B");

    @Test
    void everyHierarchyOfTheCubeStartsOnItsDefaultMember() {
        FakeEvaluator evaluator = Fake.evaluator().cube(sales).build();

        assertThat(evaluator.getMembers()).containsExactly(sales.measure("Amount"), geo.getAllMember());
        assertThat(evaluator.getNonAllMembers()).containsExactly(sales.measure("Amount"));
    }

    @Test
    void setContextAnswersThePreviousMemberAndRestoreRollsBack() {
        FakeEvaluator evaluator = Fake.evaluator().cube(sales).context(a).build();

        int savepoint = evaluator.savepoint();
        Member previous = evaluator.setContext(b);
        evaluator.setNonEmpty(true);
        evaluator.restore(savepoint);

        assertThat(previous).isSameAs(a);
        assertThat(evaluator.getContext(geo)).isSameAs(a);
        assertThat(evaluator.isNonEmpty()).isFalse();
        assertThat(evaluator.calls()).containsExactly("savepoint()", "setContext([Geo].[Geo].[B])",
                "setNonEmpty(true)", "restore(0)");
    }

    @Test
    void aPushedEvaluatorChangesWithoutTouchingItsParent() {
        FakeEvaluator evaluator = Fake.evaluator().cube(sales).context(a).build();

        Evaluator child = evaluator.push();
        child.setContext(b);

        assertThat(evaluator.getContext(geo)).isSameAs(a);
        assertThat(child.getContext(geo)).isSameAs(b);
        assertThat(evaluator.calls()).containsExactly("push()", "setContext([Geo].[Geo].[B])");
    }

    @Test
    void pushAggregationPutsTheAggregatedHierarchiesOnAll() {
        FakeEvaluator evaluator = Fake.evaluator().cube(sales).context(a).build();

        Evaluator child = evaluator.pushAggregation(List.of(List.of(a), List.of(b)));

        assertThat(child.getContext(geo)).isSameAs(geo.getAllMember());
        assertThat(evaluator.calls()).containsExactly("pushAggregation({{[Geo].[Geo].[A]}, {[Geo].[Geo].[B]}})");
    }

    @Test
    void evaluateCurrentReadsTheCellReaderAtTheCurrentContext() {
        RecordingCellReader cells = RecordingCellReader.empty().cell(5.0, a, sales.measure("Amount"));
        FakeEvaluator evaluator = Fake.evaluator().cube(sales).cellReader(cells).context(a).build();

        assertThat(evaluator.evaluateCurrent()).isEqualTo(5.0);
        evaluator.setContext(b);
        assertThat(evaluator.currentIsEmpty()).isTrue();
        assertThat(cells.reads()).containsExactly(List.of(sales.measure("Amount"), a),
                List.of(sales.measure("Amount"), b));
    }

    @Test
    void whatTheEvaluatorCannotAnswerIsRefusedByName() {
        FakeEvaluator evaluator = Fake.evaluator().build();

        assertThatThrownBy(evaluator::getCube).isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("Evaluator.getCube");
        assertThatThrownBy(() -> evaluator.format(1)).hasMessageContaining("Evaluator.format");
        assertThatThrownBy(evaluator::evaluateCurrent).hasMessageContaining("no cell reader");
    }
}
