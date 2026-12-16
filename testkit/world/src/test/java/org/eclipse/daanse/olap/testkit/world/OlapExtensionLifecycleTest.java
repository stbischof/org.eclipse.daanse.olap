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
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.Scenario;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.api.result.AllocationPolicy;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.platform.testkit.engine.EngineTestKit;
import org.junit.platform.testkit.engine.Events;

/** Runs small test classes with the extension and looks at how they ended. */
class OlapExtensionLifecycleTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";

    private static Events run(Class<?> testClass) {
        System.setProperty(FIXTURE, "true");
        try {
            return EngineTestKit.engine("junit-jupiter").selectors(selectClass(testClass)).execute().allEvents();
        } finally {
            System.clearProperty(FIXTURE);
        }
    }

    private static final String FIXTURE = "olap.extension.fixture";

    /** Two tests of the class and two {@code @Nested} classes use one connection of one world. */
    @EnabledIfSystemProperty(named = FIXTURE, matches = "true")
    static class SharedWithNested {

        @RegisterExtension
        static OlapExtension olap = OlapExtension.of(Shop.world());

        static final List<World> worlds = new ArrayList<>();
        static Connection shared;

        @BeforeAll
        static void open(World world) {
            worlds.add(world);
            shared = world.connection();
        }

        @Test
        void first(World world) {
            worlds.add(world);
            assertThatMdx(run(shared, TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
        }

        @Test
        void second() {
            assertThatMdx(run(shared, TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
        }

        @Nested
        class Inner {

            @Test
            void usesTheSameConnection(World world) {
                worlds.add(world);
                assertThatMdx(run(shared, TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
            }
        }

        @Nested
        class AfterTheInner {

            @Test
            void stillUsesTheSameConnection(Connection connection) {
                assertThatMdx(run(shared, TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
                assertThatMdx(run(connection, TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
            }
        }
    }

    @Test
    void theWorldOfAClassOutlivesItsNestedClassesAndIsClosedOnce() {
        SharedWithNested.worlds.clear();
        run(SharedWithNested.class).assertStatistics(stats -> stats.failed(0).succeeded(8));
        assertThat(SharedWithNested.worlds).hasSize(3).containsOnly(SharedWithNested.worlds.get(0));
        assertThat(SharedWithNested.olap).extracting(o -> {
            try {
                return o.world();
            } catch (IllegalStateException closed) {
                return null;
            }
        }).isNull();
    }

    /** A nested class with a world of its own. */
    @EnabledIfSystemProperty(named = FIXTURE, matches = "true")
    static class NestedWithOwnWorld {

        @RegisterExtension
        static OlapExtension olap = OlapExtension.of(Shop.world());

        @Test
        void outer(Connection connection) {
            assertThatMdx(run(connection, TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
        }

        @Nested
        class WithoutData {

            @RegisterExtension
            static OlapExtension empty = OlapExtension.of(World.of(Shop.WITHOUT_ROLES));

            @Test
            void inner(Connection connection) {
                assertThatMdx(run(connection, TOTAL)).cell(on("Measures", "Amount")).isEmpty();
            }
        }

        @Test
        void outerAgain(Connection connection) {
            assertThatMdx(run(connection, TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
        }
    }

    @Test
    void aNestedClassWithAnExtensionOfItsOwnGetsItsOwnWorld() {
        run(NestedWithOwnWorld.class).assertStatistics(stats -> stats.failed(0).succeeded(6));
    }

    /** Each repetition writes 100 into Berlin; only a fresh store shows the total of 70 again. */
    @EnabledIfSystemProperty(named = FIXTURE, matches = "true")
    static class WritesFreshPerTest {

        @RegisterExtension
        static OlapExtension olap = OlapExtension.eachTest(Shop.world());

        @RepeatedTest(2)
        void writes(Connection connection) {
            writeHundred(connection);
        }
    }

    @EnabledIfSystemProperty(named = FIXTURE, matches = "true")
    static class WritesPerClass {

        @RegisterExtension
        static OlapExtension olap = OlapExtension.of(Shop.world());

        @RepeatedTest(2)
        void writes(Connection connection) {
            writeHundred(connection);
        }
    }

    /**
     * Writes 100 into Berlin and makes it permanent, because only what is made permanent reaches the store --
     * and it is the store this is about: a world per test starts from 70 again, a world per class does not.
     */
    private static void writeHundred(Connection connection) {
        assertThatMdx(run(connection, TOTAL)).cell(on("Measures", "Amount")).hasValue(70);
        Scenario stand = connection.createScenario();
        connection.setScenario(stand);
        MdxRun.on(connection).mdx(TOTAL + " WHERE [Store].[DE].[Berlin]").onlyCell()
                .setValue(stand, 100, AllocationPolicy.EQUAL_ALLOCATION);
        stand.makePermanent("a test");
        connection.setScenario(null);
        assertThatMdx(run(connection, TOTAL)).cell(on("Measures", "Amount")).hasValue(160);
    }

    @Test
    void aWorldForEachTestStartsWithAFreshStore() {
        run(WritesFreshPerTest.class).assertStatistics(stats -> stats.failed(0).succeeded(5));
        run(WritesPerClass.class).assertStatistics(stats -> stats.failed(1));
    }

    private static QueryOutcome run(Connection connection, String mdx) {
        return MdxRun.on(connection).mdx(mdx).execute();
    }
}
