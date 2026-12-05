/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.world.Await.await;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class SlowCellSourceTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";

    private final SlowCellSource slow = SlowCellSource.holdingBack();
    private final World world = Shop.world().cellsThrough(slow::around).tracing();

    @AfterEach
    void close() {
        slow.release();
        world.close();
    }

    @Test
    void aHeldFetchGoesThroughOnceReleased() {
        RunningQuery query = world.start(TOTAL);
        await(query).untilFetchStarted();
        assertThat(query.isRunning()).isTrue();
        assertThat(slow.fetchesStarted()).isEqualTo(1);
        slow.release();
        assertThatMdx(query.outcome()).succeeded().values(70);
        assertThat(query.isRunning()).isFalse();
        assertThat(slow.fetchesGivenUp()).isZero();
    }

    @Test
    void aCancelledQueryEndsWhileItsFetchIsHeldBack() {
        RunningQuery query = world.start(TOTAL);
        await(query).untilFetchStarted();
        query.cancel();
        assertThatMdx(query.outcome()).failed().wasCancelled();
        assertThat(slow.fetchesGivenUp()).isEqualTo(1);
        assertThatThrownBy(() -> assertThatMdx(query.outcome()).failed().timedOut())
                .hasMessageContaining("expected the query to end by a query timeout");
    }

    @Test
    void aHeldFetchGivesUpWhenItsQueryIsCancelled() {
        List<CellQuery> asked = new ArrayList<>();
        SlowCellSource alone = SlowCellSource.holdingBack();
        alone.around((query, context, sink) -> asked.add(query));
        alone.fetch(null, cancelled(), (coordinate, measure, value) -> {
        });
        assertThat(alone.fetchesGivenUp()).isEqualTo(1);
        assertThat(asked).isEmpty();
    }

    @Test
    void aReleasedSourceWithoutDelegateSaysWhatIsMissing() {
        SlowCellSource alone = SlowCellSource.holdingBack();
        alone.release();
        assertThatIllegalStateException().isThrownBy(() -> alone.fetch(null, QueryContext.UNBOUNDED,
                (coordinate, measure, value) -> {
                })).withMessageContaining("around(source)");
    }

    @Test
    void waitingForAFetchThatNeverComesFailsInTime() {
        slow.release();
        RunningQuery query = world.start(TOTAL);
        await(query).untilEnded();
        long start = System.nanoTime();
        assertThatThrownBy(() -> await(query).atMost(Duration.ofMillis(50)).until(q -> false, "nothing"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContainingAll("waited 50 ms for nothing", "ended");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void aQueryThatRunsTooLongFailsTheWaitForItsOutcome() {
        RunningQuery query = world.start(TOTAL);
        await(query).untilFetchStarted();
        assertThatThrownBy(() -> query.outcome(Duration.ofMillis(20))).hasMessageContaining("still runs after 20 ms");
    }

    @Test
    void aQueryOutsideATracedWorldDoesNotKnowItsFetches() {
        try (World plain = Shop.world()) {
            RunningQuery query = RunningQuery.start(plain.connection(), TOTAL);
            assertThatIllegalStateException().isThrownBy(query::hasStartedAFetch).withMessageContaining("traced");
            assertThatMdx(query.outcome()).succeeded().values(70);
        }
    }

    private static QueryContext cancelled() {
        return new QueryContext() {
            @Override
            public boolean isCancelled() {
                return true;
            }

            @Override
            public Optional<Instant> deadline() {
                return Optional.empty();
            }
        };
    }
}
