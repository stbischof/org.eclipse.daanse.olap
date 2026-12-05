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

import org.eclipse.daanse.olap.api.calc.BooleanCalc;
import org.eclipse.daanse.olap.api.calc.DoubleCalc;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.junit.jupiter.api.Test;

class RecordingCalcTest {

    private final Evaluator token = Evaluators.token();

    private static boolean or(BooleanCalc left, BooleanCalc right, Evaluator evaluator) {
        return left.evaluate(evaluator) || right.evaluate(evaluator);
    }

    @Test
    void countsEachEvaluationAndKeepsTheEvaluator() {
        RecordingCalc<DoubleCalc> three = RecordingCalc.of(Calcs.of(3.0));

        assertThat(three.calc().evaluate(token)).isEqualTo(3.0);
        assertThat(three.calc().evaluate(token)).isEqualTo(3.0);

        assertThat(three.evaluationCount()).isEqualTo(2);
        assertThat(three.evaluators()).containsExactly(token, token);
        assertThat(three).hasToString("Calcs.of(3.0) evaluated 2 times");
    }

    @Test
    void showsThatAShortCircuitNeverEvaluatesTheRightSide() {
        RecordingCalc<BooleanCalc> right = RecordingCalc.of(Calcs.of(false));

        assertThat(or(Calcs.of(true), right.calc(), token)).isTrue();

        assertThat(right.evaluationCount()).isZero();
    }

    @Test
    void keepsTheCalcInterfaceAndPassesFailuresThrough() {
        IllegalStateException error = new IllegalStateException("child failed");
        RecordingCalc<DoubleCalc> failing = RecordingCalc.of(Calcs.failing(DoubleCalc.class, error));

        assertThat(failing.calc()).isInstanceOf(DoubleCalc.class);
        assertThatThrownBy(() -> failing.calc().evaluate(token)).isSameAs(error);
        assertThat(failing.evaluationCount()).isEqualTo(1);
    }
}
