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
package org.eclipse.daanse.olap.itests.common.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.world.Await.await;
import static org.eclipse.daanse.olap.testkit.world.ConcurrentQueries.assertThatConcurrently;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.testkit.world.RunningQuery;
import org.eclipse.daanse.olap.testkit.world.SlowCellSource;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * A query that a client cancels ends as cancelled, and the context keeps answering every other thread.
 *
 * <pre>
 * Store        Channel   Amount
 * DE / Berlin  Shop        10
 * DE / Jena    Web         20
 * FR / Paris   Shop        40
 * </pre>
 */
// the interrupt flag: ExecutionEndStateTest
class CancelledQueryTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";
    private static final String CITIES =
            "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";

    @Nested
    class WhenAQueryIsCancelledWhileItLoads {

        @Test
        void itEndsAsCancelledAndTheSourceGivesItsFetchUp() {
            SlowCellSource slow = SlowCellSource.holdingBack();
            try (World world = ConcurrentQueriesTest.shop().cellsThrough(slow::around).tracing()) {
                RunningQuery query = world.start(TOTAL);
                await(query).untilFetchStarted();

                query.cancel();

                assertThatMdx(query.outcome()).failed().wasCancelled().withMessageContaining("Query canceled");
                assertThat(slow.fetchesGivenUp()).isEqualTo(1);
            } finally {
                slow.release();
            }
        }

        @Test
        void aQueryOverOtherCellsStillGetsTheValuesItExpects() {
            SlowCellSource slow = SlowCellSource.holdingBack();
            try (World world = ConcurrentQueriesTest.shop().cellsThrough(slow::around).tracing()) {
                RunningQuery cancelled = world.start(TOTAL);
                await(cancelled).untilFetchStarted();
                cancelled.cancel();
                assertThatMdx(cancelled.outcome()).failed().wasCancelled();
                slow.release();

                assertThatConcurrently(world)
                        .asking(CITIES, 10, 20, 40)
                        .runs(3, 4)
                        .ranAtLeast(12)
                        .allAgree();
            } finally {
                slow.release();
            }
        }

        @Disabled("""
                Soll: the cells a cancelled query gave up are read anew, so the same query run again \
                holds its value.
                Ist: a later run of the same query reads 'empty' for [Measures].[Amount] instead of \
                70, and which run it hits depends on the timing.
                Narrowed: SourceCellReader.loadPending promises exactly this in its own javadoc and \
                keeps it - a block whose fetch was given up is left out of 'answered', and only \
                'answered' reaches the cells kept across queries (the one shared.put of the class). \
                So the empty does not come from there.
                Retried: unparked and run sixteen times on its own - ten with the shared \
                number formatter fixed and six with that fix taken out again - and it was green every \
                time. So the formatter race, which makes exactly this symptom elsewhere, is not the \
                cause here, and running the case on its own does not reproduce what was recorded. \
                What is still missing is a way to make it red: the recorded failure was seen under \
                the load of the whole reactor, so the case needs either that load or a source that \
                holds the fetch long enough to force the order. Parked again rather than released, \
                because a case that cannot be made red must not be called fixed.""")
        @Test
        void theSameQueryRunAgainReadsItsCellsAnew() {
            SlowCellSource slow = SlowCellSource.holdingBack();
            try (World world = ConcurrentQueriesTest.shop().cellsThrough(slow::around).tracing()) {
                RunningQuery cancelled = world.start(TOTAL);
                await(cancelled).untilFetchStarted();
                cancelled.cancel();
                assertThatMdx(cancelled.outcome()).failed().wasCancelled();
                slow.release();

                assertThatConcurrently(world).asking(TOTAL, 70).runs(3, 4).ranAtLeast(12).allAgree();
            } finally {
                slow.release();
            }
        }
    }

    /** A member source that holds back the children it is asked for until the query is cancelled or released. */
    static final class HeldMembers implements MemberSource {

        private final MemberSource behind;
        final CountDownLatch reached = new CountDownLatch(1);
        final AtomicBoolean sawCancel = new AtomicBoolean();
        volatile boolean released;

        HeldMembers(MemberSource behind) {
            this.behind = behind;
        }

        @Override
        public List<MemberSpec> roots(
                HierarchyRef hierarchy,
                ContextHint hint,
                QueryContext context) {
            return behind.roots(hierarchy, hint, context);
        }

        @Override
        public Map<MemberRef,
                List<MemberSpec>> children(
                List<MemberRef> parents,
                ContextHint hint,
                QueryContext context) {
            reached.countDown();
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!released && System.nanoTime() < until) {
                if (context.isCancelled()) {
                    sawCancel.set(true);
                    throw new IllegalStateException("the reading was given up");
                }
                LockSupport.parkNanos(1_000_000);
            }
            return behind.children(parents, hint, context);
        }
    }

    /**
     * A query cancelled while its members are read: the member source sees the cancel in the context it is
     * given and gives up, and the query ends as cancelled.
     */
    @Test
    void aQueryCancelledWhileItsMembersAreReadEndsAsCancelledAndTheSourceSeesIt() throws Exception {
        HeldMembers[] held = new HeldMembers[1];
        try (World world = ConcurrentQueriesTest.shop().membersThrough(source -> held[0] = new HeldMembers(source))) {
            RunningQuery query = world.start(CITIES);
            assertThat(held[0].reached.await(30, TimeUnit.SECONDS)).isTrue();

            query.cancel();

            assertThatMdx(query.outcome()).failed().wasCancelled();
            assertThat(held[0].sawCancel).isTrue();
        } finally {
            if (held[0] != null) {
                held[0].released = true;
            }
        }
    }

    /**
     * A query that waits for the members another query is still reading can be cancelled while it waits: it
     * ends as cancelled at once, and the query that reads goes on and answers when its source lets go.
     */
    @Test
    void aQueryWaitingForAnotherQuerysMemberLoadCanBeCancelledThere() throws Exception {
        HeldMembers[] held = new HeldMembers[1];
        try (World world = ConcurrentQueriesTest.shop().membersThrough(source -> held[0] = new HeldMembers(source))) {
            RunningQuery reading = world.start(CITIES);
            assertThat(held[0].reached.await(30, TimeUnit.SECONDS)).isTrue();
            RunningQuery waiting = world.start(CITIES);
            Thread.sleep(200);

            waiting.cancel();
            assertThatMdx(waiting.outcome(Duration.ofSeconds(5))).failed().wasCancelled();
            assertThat(reading.isRunning()).as("the reading query is still held").isTrue();

            held[0].released = true;
            assertThatMdx(reading.outcome()).succeeded();
        } finally {
            if (held[0] != null) {
                held[0].released = true;
            }
        }
    }
}
