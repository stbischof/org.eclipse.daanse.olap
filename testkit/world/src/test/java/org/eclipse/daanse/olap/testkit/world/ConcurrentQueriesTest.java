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
import static org.eclipse.daanse.olap.testkit.world.ConcurrentQueries.assertThatConcurrently;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.locks.ReentrantLock;

import org.eclipse.daanse.olap.testkit.world.ConcurrentQueries.Deviation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class ConcurrentQueriesTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";
    private static final String CITIES =
            "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";
    private static final String COUNTRIES =
            "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[Country].Members ON 1 FROM [Sales]";

    private final World world = Shop.world();

    @AfterEach
    void close() {
        world.close();
    }

    @Test
    void everyThreadSeesTheValuesTheTableNames() {
        assertThatConcurrently(world)
                .asking(TOTAL, 70)
                .asking(CITIES, 10, 20, 40)
                .asking(COUNTRIES, 30, 40)
                .runs(4, Duration.ofMillis(300))
                .ranAtLeast(4)
                .allAgree();
    }

    @Test
    void everyRoundOfEveryThreadSeesThemToo() {
        assertThatConcurrently(world)
                .asking(CITIES, 10, 20, 40)
                .asking(COUNTRIES, 30, 40)
                .runs(3, 5)
                .ranAtLeast(15)
                .allAgree();
    }

    @Test
    void flushingTheCellsBetweenRoundsChangesNoValue() {
        assertThatConcurrently(world)
                .asking(CITIES, 10, 20, 40)
                .asking(TOTAL, 70)
                .flushingCellsBetweenRounds()
                .runs(3, 4)
                .allAgree();
    }

    @Test
    void aValueThatDiffersIsNamedWithThreadRoundAndQuery() {
        ConcurrentRun run = assertThatConcurrently(world).asking(TOTAL, 71).runs(2, 2);

        assertThat(run.deviations()).hasSize(4).allSatisfy(deviation -> {
            assertThat(deviation.thread()).startsWith("concurrent-queries-");
            assertThat(deviation.round()).isBetween(1, 2);
            assertThat(deviation.mdx()).isEqualTo(TOTAL);
            assertThat(deviation.problem()).contains("71").contains("70");
        });
        assertThatThrownBy(run::allAgree).isInstanceOf(AssertionFailedError.class)
                .hasMessageContainingAll("4 deviations", "thread | round | query | expected and actual", "round 1");
    }

    @Test
    void aQueryThatDoesNotEvenRunIsReportedInsteadOfEndingTheThreadSilently() {
        ConcurrentRun run = assertThatConcurrently(world)
                .asking("SELECT {[Measures].[Nothing]} ON 0 FROM [Sales]")
                .runs(2, 1);

        assertThat(run.deviations()).hasSize(2);
        assertThat(run.deviations()).allSatisfy(deviation -> assertThat(deviation.problem()).contains("Nothing"));
        assertThatThrownBy(run::allAgree).hasMessageContaining("2 deviations");
    }

    @Test
    void theSameSeedAsksTheSameQueriesInTheSameOrder() {
        List<String> first = askedWithSeed(7);
        List<String> again = askedWithSeed(7);
        List<String> other = askedWithSeed(8);

        assertThat(first).isEqualTo(again).hasSize(6);
        assertThat(other).isNotEqualTo(first);
    }

    @Test
    void aRunWithoutAQuerySaysWhatIsMissing() {
        assertThatIllegalStateException().isThrownBy(() -> assertThatConcurrently(world).runs(2, 1))
                .withMessageContaining("asking(mdx, expected...)");
    }

    @Test
    void aRunThatRanTooFewQueriesFailsWithBothNumbers() {
        ConcurrentRun run = assertThatConcurrently(world).asking(TOTAL, 70).runs(1, 1);

        assertThatThrownBy(() -> run.ranAtLeast(5))
                .hasMessageContaining("expected at least 5 executions, 1 threads made 1");
    }

    @Test
    void deadlockedThreadsNamesTheThreadsThatWaitForEachOther() throws InterruptedException {
        ReentrantLock left = new ReentrantLock();
        ReentrantLock right = new ReentrantLock();
        CyclicBarrier both = new CyclicBarrier(2);
        Thread one = holdsOneAndWaitsForTheOther(left, right, both, "deadlock-probe-one");
        Thread two = holdsOneAndWaitsForTheOther(right, left, both, "deadlock-probe-two");
        try {
            List<String> stuck = deadlockedWithin(Duration.ofSeconds(2));

            assertThat(stuck).hasSize(2)
                    .anySatisfy(name -> assertThat(name).startsWith("deadlock-probe-one waits for"))
                    .anySatisfy(name -> assertThat(name).startsWith("deadlock-probe-two waits for"));
        } finally {
            one.interrupt();
            two.interrupt();
            one.join(Duration.ofSeconds(2));
            two.join(Duration.ofSeconds(2));
        }
    }

    private List<String> askedWithSeed(long seed) {
        return assertThatConcurrently(world)
                .asking(TOTAL, "wrong")
                .asking(CITIES, "wrong")
                .asking(COUNTRIES, "wrong")
                .choosingWithSeed(seed)
                .runs(1, 6)
                .deviations().stream().map(Deviation::mdx).toList();
    }

    private static List<String> deadlockedWithin(Duration limit) {
        long end = System.nanoTime() + limit.toNanos();
        List<String> stuck = ConcurrentQueries.deadlockedThreads();
        while (stuck.isEmpty() && System.nanoTime() < end) {
            Thread.onSpinWait();
            stuck = ConcurrentQueries.deadlockedThreads();
        }
        return stuck;
    }

    private static Thread holdsOneAndWaitsForTheOther(ReentrantLock held, ReentrantLock wanted, CyclicBarrier both,
            String name) {
        Thread thread = new Thread(() -> {
            held.lock();
            try {
                both.await();
                wanted.lockInterruptibly();
                wanted.unlock();
            } catch (InterruptedException | BrokenBarrierException expected) {
                Thread.currentThread().interrupt();
            } finally {
                held.unlock();
            }
        }, name);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }
}
