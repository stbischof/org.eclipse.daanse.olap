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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;

/**
 * A query a test asks from a thread it started is written to the ledger as that test's: its class and its method, not
 * the test that ran before on the same thread, nor one that runs beside it at the same time.
 */
@Isolated
class AQueryFromAThreadOfTheTestIsTheTestsTest {

    private static final String FIXTURE = "olap.ledger.thread.fixture";

    private static final String BY_COUNTRY = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[Country].Members ON 1"
            + " FROM [Sales]";

    private static final String OWN_THREAD = "asked from a thread of the test";

    /** Asks the world from a new thread and waits for it. */
    static void askFromAThreadOfItsOwn() throws InterruptedException {
        try (World world = Shop.world()) {
            Thread thread = new Thread(() -> world.run(Ask.skip(OWN_THREAD, BY_COUNTRY)), "a thread of the test");
            thread.start();
            thread.join(TimeUnit.MINUTES.toMillis(1));
        }
    }

    /** Per query asked from a thread of a test: its class and method as the ledger wrote them. */
    private static List<String> askers(Path dir) throws Exception {
        try (Stream<Path> files = Files.list(dir)) {
            return files.flatMap(f -> {
                try {
                    return Files.readAllLines(f).stream();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).filter(line -> line.startsWith("{\"record\":\"query\"") && line.contains("\"skip\":\"" + OWN_THREAD))
                    .map(line -> line.substring(0, line.indexOf(",\"art\":"))).sorted().toList();
        }
    }

    private static String asker(Class<?> type, String method) {
        return "{\"record\":\"query\",\"class\":\"" + type.getName() + "\",\"method\":\"" + method + "\"";
    }

    /** Runs a class of tests below with JUnit, its tests concurrent or not. */
    private static void run(Class<?> tests, boolean concurrent, Path ledger) {
        System.setProperty(FIXTURE, "true");
        System.setProperty(WorldLedger.PROPERTY, ledger.toString());
        try {
            SummaryGeneratingListener summary = new SummaryGeneratingListener();
            LauncherFactory.create().execute(LauncherDiscoveryRequestBuilder.request().selectors(selectClass(tests))
                    .configurationParameter("junit.jupiter.execution.parallel.enabled", String.valueOf(concurrent))
                    .configurationParameter("junit.jupiter.execution.parallel.mode.default", "concurrent")
                    .configurationParameter("junit.jupiter.execution.parallel.config.strategy", "fixed")
                    .configurationParameter("junit.jupiter.execution.parallel.config.fixed.parallelism", "2")
                    .build(), summary);
            assertThat(summary.getSummary().getTotalFailureCount()).as("failures of " + tests.getSimpleName())
                    .isZero();
            assertThat(summary.getSummary().getTestsSucceededCount()).as("tests of " + tests.getSimpleName())
                    .isEqualTo(2);
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
            System.clearProperty(FIXTURE);
        }
    }

    @Test
    void aThreadTheTestStartsAsksAsTheTest(@TempDir Path dir) throws Exception {
        System.setProperty(WorldLedger.PROPERTY, dir.toString());
        try {
            askFromAThreadOfItsOwn();
        } finally {
            System.clearProperty(WorldLedger.PROPERTY);
        }
        assertThat(askers(dir)).containsExactly(asker(getClass(), "aThreadTheTestStartsAsksAsTheTest"));
    }

    /** The second test on a thread starts its thread before it asks anything itself: the thread is still its own. */
    @Test
    void aTestDoesNotHandItsThreadsToTheNextTest(@TempDir Path dir) throws Exception {
        run(OneAfterTheOther.class, false, dir);
        assertThat(askers(dir)).containsExactly(asker(OneAfterTheOther.class, "first"),
                asker(OneAfterTheOther.class, "second"));
    }

    /** Two tests at the same time, each with a thread of its own: each thread asks as its test. */
    @Test
    void twoTestsAtOnceKeepTheirThreadsApart(@TempDir Path dir) throws Exception {
        run(BesideEachOther.class, true, dir);
        assertThat(askers(dir)).containsExactly(asker(BesideEachOther.class, "left"),
                asker(BesideEachOther.class, "right"));
    }

    @EnabledIfSystemProperty(named = FIXTURE, matches = "true")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    @Execution(ExecutionMode.SAME_THREAD)
    static class OneAfterTheOther {

        @Test
        @Order(1)
        void first() throws Exception {
            try (World world = Shop.world()) {
                world.run(Ask.skip("asked on the test's own thread", BY_COUNTRY));
            }
            askFromAThreadOfItsOwn();
        }

        @Test
        @Order(2)
        void second() throws Exception {
            askFromAThreadOfItsOwn();
        }
    }

    @EnabledIfSystemProperty(named = FIXTURE, matches = "true")
    @Execution(ExecutionMode.CONCURRENT)
    static class BesideEachOther {

        static final CyclicBarrier BOTH = new CyclicBarrier(2);

        @Test
        void left() throws Exception {
            BOTH.await(1, TimeUnit.MINUTES);
            askFromAThreadOfItsOwn();
        }

        @Test
        void right() throws Exception {
            BOTH.await(1, TimeUnit.MINUTES);
            askFromAThreadOfItsOwn();
        }
    }
}
