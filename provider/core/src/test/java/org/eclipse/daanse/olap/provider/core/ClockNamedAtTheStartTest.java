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
package org.eclipse.daanse.olap.provider.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.provider.core.testkit.Shop;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** How long the running query still has is read off the clock the start names, not off the machine. */
class ClockNamedAtTheStartTest {

    private static final Instant NOON = Instant.parse("2026-09-21T12:00:00Z");

    private static final class MovableClock extends Clock {

        private Instant now = NOON;

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        void moveOn(Duration by) {
            now = now.plus(by);
        }
    }

    private static OlapProvider.Starter shop() {
        MemoryStore store = MemoryStore.of(Shop.CATALOG).declareMembersFromFacts();
        Shop.facts(store);
        return OlapProvider.context(Shop.CATALOG).members(store).cells(store);
    }

    private static QueryContext aQueryOf(ProviderContext context) {
        Execution execution = new ExecutionImpl(
                context.getConnectionWithDefaultRole().createStatement(), Optional.empty());
        return context.queryContext(execution);
    }

    @Nested
    class WhenTheCatalogSetsNoBudget {

        @Test
        void theSourceIsToldThatTheQueryHasAllTheTime() {
            try (ProviderContext context = shop().clock(new MovableClock()).start()) {
                assertThat(aQueryOf(context).deadline())
                        .describedAs("the deadline of a query that has no budget").isEmpty();
            }
        }
    }

    @Nested
    class WhenTheCatalogSetsABudget {

        @Test
        void theSourceIsToldWhenTheBudgetRunsOut() {
            try (ProviderContext context = shop().clock(new MovableClock())
                    .config("executeDuration", 5000).start()) {
                assertThat(aQueryOf(context).deadline())
                        .describedAs("the moment a budget of five seconds runs out").contains(
                                NOON.plusSeconds(5));
            }
        }

        @Test
        void theBudgetRunsOutAsSoonAsTheClockMovesPastIt() {
            MovableClock clock = new MovableClock();
            try (ProviderContext context = shop().clock(clock).config("executeDuration", 5000).start()) {
                QueryContext running = aQueryOf(context);

                clock.moveOn(Duration.ofSeconds(6));

                assertThat(running.deadline().orElseThrow())
                        .describedAs("the deadline six seconds after a budget of five started")
                        .isBefore(context.clock().instant());
            }
        }

        @Test
        void aBudgetInAnotherUnitIsReadInThatUnit() {
            try (ProviderContext context = shop().clock(new MovableClock()).config("executeDuration", 2)
                    .config("executeDurationUnit", "MINUTES").start()) {
                assertThat(aQueryOf(context).deadline())
                        .describedAs("the moment a budget of two minutes runs out")
                        .contains(NOON.plusSeconds(120));
            }
        }
    }

    @Nested
    class WhenTheStartNamesNoClock {

        @Test
        void theContextReadsTheMachinesClock() {
            try (ProviderContext context = shop().start()) {
                // the machine's clock in its own zone: Now() and Date() read the wall clock off it
                assertThat(context.clock()).describedAs("the clock of a context started without one")
                        .isEqualTo(Clock.systemDefaultZone());
            }
        }
    }
}
