/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.time.Duration;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class FailureAssertTest {

    private static final QueryOutcome FAILED = QueryOutcome.failed("SELECT",
            new RuntimeException("query failed", new IllegalStateException("MDX object 'Nowhere' not found",
                    new MdxRunTest.QueryTimeoutException("Query timeout of 1 seconds reached"))),
            Duration.ofMillis(12));

    private static final QueryOutcome SLOW = QueryOutcome.succeeded("SELECT", ResultView.of(Shop.twoByTwo()),
            Duration.ofMillis(350), OptionalInt.empty(), OptionalInt.empty());

    @Test
    void theFailureIsCheckedOverItsWholeChainOfCauses() {
        assertThatMdx(FAILED).failed().timedOut().withMessageContaining("Nowhere")
                .withCauseNamed("IllegalStateException");

        assertThatThrownBy(() -> assertThatMdx(FAILED).failed().withMessageContaining("Somewhere"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("expected the failure to say \"Somewhere\"")
                .hasMessageContaining("caused by IllegalStateException: MDX object 'Nowhere' not found");
        assertThatThrownBy(() -> assertThatMdx(FAILED).failed().wasCancelled())
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("expected the query to end by a cancel")
                .hasMessageContaining("caused by QueryTimeoutException: Query timeout of 1 seconds reached");
    }

    @Test
    void aFailedQueryIsNoResultAndAResultIsNoFailure() {
        assertThatThrownBy(() -> assertThatMdx(FAILED).succeeded()).isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("expected a result, but the query failed")
                .hasMessageContaining("RuntimeException: query failed");
        assertThatThrownBy(() -> assertThatMdx(FAILED).cell("Berlin", "Amount"))
                .isInstanceOf(AssertionFailedError.class).hasMessageContaining("expected a result");
        assertThatThrownBy(() -> assertThatMdx(SLOW).failed()).isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("expected the query to fail, but it gave a result");
    }

    @Test
    void theRunTimeIsCheckedAgainstALimit() {
        assertThatMdx(SLOW).completedWithin(Duration.ofSeconds(1));

        assertThatThrownBy(() -> assertThatMdx(SLOW).completedWithin(Duration.ofMillis(200)))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("expected the query to complete within 200 ms, it took 350 ms");
        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).completedWithin(Duration.ofSeconds(1)))
                .isInstanceOf(AssertionFailedError.class).hasMessageContaining("no measured run");
    }
}
