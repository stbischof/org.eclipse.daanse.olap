/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.execution.QueryCanceledException;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeExecutionChain;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CancellationCheckerIntervalTest {

    private static FakeExecutionChain chainWithInterval(int interval) {
        return Fake.evaluator().config("checkCancelOrTimeoutInterval", interval).buildChain();
    }

    @ParameterizedTest(name = "interval {0}: {1} checks in iterations 0 to 9")
    @CsvSource({ "1, 10", "3, 4", "0, 0", "-1, 0" })
    void checksOnlyAtIterationsDivisibleByAPositiveInterval(int interval, int expectedChecks) {
        FakeExecutionChain chain = chainWithInterval(interval);

        for (int iteration = 0; iteration < 10; iteration++) {
            CancellationChecker.checkCancelOrTimeout(iteration, chain.execution());
        }

        assertThat(chain.checkCount()).isEqualTo(expectedChecks);
    }

    @Test
    void iterationsBeyondTheIntRangeCountTheSameWay() {
        FakeExecutionChain chain = chainWithInterval(3);

        CancellationChecker.checkCancelOrTimeout(3_000_000_000L, chain.execution());
        CancellationChecker.checkCancelOrTimeout(3_000_000_001L, chain.execution());

        assertThat(chain.checkCount()).isEqualTo(1);
    }

    @Test
    void theIntervalIsReadAgainOnEveryCall() {
        FakeExecutionChain chain = chainWithInterval(1000);

        CancellationChecker.checkCancelOrTimeout(2, chain.execution());
        chain.configure("checkCancelOrTimeoutInterval", 2);
        CancellationChecker.checkCancelOrTimeout(2, chain.execution());

        assertThat(chain.checkCount()).isEqualTo(1);
    }

    @Test
    void withoutExecutionNothingIsChecked() {
        assertThatCode(() -> CancellationChecker.checkCancelOrTimeout(3, null)).doesNotThrowAnyException();
    }

    @Test
    void theCancellationOfTheExecutionPassesThroughUnchanged() {
        FakeExecutionChain chain = Fake.evaluator().config("checkCancelOrTimeoutInterval", 1).cancelled().buildChain();

        assertThatThrownBy(() -> CancellationChecker.checkCancelOrTimeout(0, chain.execution()))
                .isExactlyInstanceOf(QueryCanceledException.class)
                .hasMessage("canceled by the fake execution at check 1");
    }
}
