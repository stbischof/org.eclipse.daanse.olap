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

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.element.Cube;

/**
 * Several threads asking one world the queries of a table of MDX and its expected values, over a number of
 * rounds or for a while, each deviation written down with thread, round and query.
 *
 * <pre>{@code
 * assertThatConcurrently(world)
 *     .asking("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]", 70)
 *     .runs(4, Duration.ofMillis(300))
 *     .allAgree();
 * }</pre>
 *
 * <p>Which thread asks which query is drawn from a seed, so a run repeats itself. A thread that throws is
 * reported like a deviation instead of ending silently, and when the threads do not finish in time the
 * deadlocked ones are named.
 */
public final class ConcurrentQueries {

    /** How much longer than asked the run waits before it looks for a deadlock. */
    public static final Duration GRACE = Duration.ofSeconds(10);

    /** One query of the table, with the values every run of it must hold. */
    record Ask(String mdx, Object[] expected) {
    }

    /**
     * One execution that did not hold its expectation, or threw.
     *
     * @param thread  the name of the thread that ran the query
     * @param round   the round of that thread, counted from 1
     * @param mdx     the query as it was asked
     * @param problem what the expectation said and what came back
     */
    public record Deviation(String thread, int round, String mdx, String problem) {

        /** The deviation in one line, as {@code "thread-1 round 3: <mdx>: <problem>"}. */
        public String describe() {
            return thread + " round " + round + ": " + mdx + ": " + problem;
        }
    }

    private final World world;
    private final List<Ask> asks = new ArrayList<>();
    private long seed = 20260921L;
    private boolean flushing;
    /** What a thread does between two readings; the rounds take turns through these. */
    private final List<java.util.function.Consumer<World>> forgettings = new ArrayList<>();

    private ConcurrentQueries(World world) {
        this.world = Objects.requireNonNull(world, "world");
    }

    /** The threads of the coming run all ask this world. */
    public static ConcurrentQueries assertThatConcurrently(World world) {
        return new ConcurrentQueries(world);
    }

    /** One row of the table: a query and the values it holds in reading order, COLUMNS counting fastest. */
    public ConcurrentQueries asking(String mdx, Object... expected) {
        asks.add(new Ask(Objects.requireNonNull(mdx, "mdx"), expected));
        return this;
    }

    /** The seed the threads draw their queries from; the same seed asks in the same order again. */
    public ConcurrentQueries choosingWithSeed(long value) {
        seed = value;
        return this;
    }

    /** After every round the thread forgets the cells of every cube, the way a client flushes them. */
    public ConcurrentQueries flushingCellsBetweenRounds() {
        flushing = true;
        return this;
    }

    /**
     * After every round the thread does this, the way a client forgetting something would.
     *
     * <p>Named more than once, the rounds take turns through them: the first round the first, the second
     * the second, and round again. That is how several kinds of forgetting meet several readers without a
     * test having to steer the threads.
     *
     * @param what something a client may do to a world between two readings
     */
    public ConcurrentQueries forgettingBetweenRounds(java.util.function.Consumer<World> what) {
        forgettings.add(Objects.requireNonNull(what, "what"));
        return this;
    }

    /** Every thread asks this many queries, then ends. */
    public ConcurrentRun runs(int threads, int rounds) {
        return run(threads, rounds, null);
    }

    /** Every thread asks queries until the time is up, at least one each. */
    public ConcurrentRun runs(int threads, Duration duration) {
        return run(threads, Integer.MAX_VALUE, Objects.requireNonNull(duration, "duration"));
    }

    private ConcurrentRun run(int threads, int rounds, Duration duration) {
        if (asks.isEmpty()) {
            throw new IllegalStateException("No query to ask; name one with asking(mdx, expected...)");
        }
        List<Deviation> deviations = new CopyOnWriteArrayList<>();
        AtomicInteger executions = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        List<Thread> workers = new ArrayList<>();
        long end = duration == null ? 0 : System.nanoTime() + duration.toNanos();
        for (int t = 0; t < threads; t++) {
            int index = t;
            Thread worker = new Thread(() -> {
                awaitStart(start);
                Random draw = new Random(seed + index);
                for (int round = 1; round <= rounds && (duration == null || System.nanoTime() < end); round++) {
                    ask(asks.get(draw.nextInt(asks.size())), round, deviations, executions);
                }
                done.countDown();
            }, "concurrent-queries-" + t);
            worker.setDaemon(true);
            workers.add(worker);
            worker.start();
        }
        start.countDown();
        List<String> stuck = awaitEnd(done, duration == null ? GRACE : duration.plus(GRACE), workers);
        return new ConcurrentRun(threads, executions.get(), List.copyOf(deviations), stuck);
    }

    private void ask(Ask ask, int round, List<Deviation> deviations, AtomicInteger executions) {
        String thread = Thread.currentThread().getName();
        try {
            assertThatMdx(world.run(ask.mdx())).succeeded().values(ask.expected());
            if (flushing) {
                flushCells();
            }
            if (!forgettings.isEmpty()) {
                forgettings.get(Math.floorMod(round - 1, forgettings.size())).accept(world);
            }
        } catch (AssertionError disagreed) {
            deviations.add(new Deviation(thread, round, ask.mdx(), disagreed.getMessage()));
        } catch (RuntimeException thrown) {
            deviations.add(new Deviation(thread, round, ask.mdx(), "threw " + thrown));
        } finally {
            executions.incrementAndGet();
        }
    }

    private void flushCells() {
        CacheControl control = world.connection().getCacheControl(null);
        for (Cube cube : world.reader().getCubes()) {
            control.flush(control.createMeasuresRegion(cube));
        }
    }

    private static void awaitStart(CountDownLatch start) {
        try {
            start.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static List<String> awaitEnd(CountDownLatch done, Duration limit, List<Thread> workers) {
        try {
            if (done.await(limit.toMillis(), TimeUnit.MILLISECONDS)) {
                return List.of();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        List<String> stuck = new ArrayList<>(deadlockedThreads());
        if (stuck.isEmpty()) {
            workers.stream().filter(Thread::isAlive).map(Thread::getName).forEach(stuck::add);
        }
        return stuck;
    }

    /** The names of the threads the machine holds in a deadlock right now, empty when there is none. */
    public static List<String> deadlockedThreads() {
        long[] ids = ManagementFactory.getThreadMXBean().findDeadlockedThreads();
        if (ids == null) {
            return List.of();
        }
        return List.of(ManagementFactory.getThreadMXBean().getThreadInfo(ids)).stream()
                .filter(Objects::nonNull).map(info -> info.getThreadName() + " waits for " + info.getLockName())
                .toList();
    }
}
