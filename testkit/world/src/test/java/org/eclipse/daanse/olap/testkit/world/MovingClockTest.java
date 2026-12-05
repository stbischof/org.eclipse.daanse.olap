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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** A clock the test moves on lets the deadline of a query pass while no time passes in reality. */
class MovingClockTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";
    private static final Instant NOON = Instant.parse("2026-09-21T12:00:00Z");

    /** The deadline the running query told the cell source, one entry per fetch. */
    private static CellSource writingDownTheDeadline(CellSource source, List<Optional<Instant>> seen) {
        return (query, context, sink) -> {
            seen.add(context.deadline());
            source.fetch(query, context, sink);
        };
    }

    @Nested
    class WhenAWorldReadsAClockThatStandsStill {

        @Test
        void aQueryWithoutABudgetTellsTheSourceItHasAllTheTime() {
            List<Optional<Instant>> seen = new ArrayList<>();
            try (World world = Shop.world().clock(MovingClock.standingStillAt(NOON)).config("queryTimeout", 0)
                    .cellsThrough(source -> writingDownTheDeadline(source, seen))) {
                world.run(TOTAL);

                assertThat(seen).describedAs("the deadline of a query that has no budget")
                        .containsExactly(Optional.empty());
            }
        }

        @Test
        void aQueryWithABudgetTellsTheSourceWhenItRunsOut() {
            MovingClock clock = MovingClock.standingStillAt(NOON);
            List<Optional<Instant>> seen = new ArrayList<>();
            try (World world = Shop.world().clock(clock).config("executeDuration", 5000)
                    .cellsThrough(source -> writingDownTheDeadline(source, seen))) {
                world.run(TOTAL);

                assertThat(seen).hasSize(1);
                assertThat(seen.get(0).orElseThrow())
                        .describedAs("the moment a budget of five seconds runs out")
                        .isAfter(NOON.plusSeconds(4)).isBeforeOrEqualTo(NOON.plusSeconds(5));
            }
        }

        @Test
        void movingTheClockOnLetsThatDeadlinePassWithoutAnybodyWaiting() {
            MovingClock clock = MovingClock.standingStillAt(NOON);
            List<Optional<Instant>> seen = new ArrayList<>();
            try (World world = Shop.world().clock(clock).config("executeDuration", 5000)
                    .cellsThrough(source -> writingDownTheDeadline(source, seen))) {
                world.run(TOTAL);
                Instant deadline = seen.get(0).orElseThrow();
                assertThat(deadline).describedAs("the deadline while the query ran").isAfter(clock.instant());

                clock.moveOn(Duration.ofSeconds(6));

                assertThat(deadline).describedAs("the same deadline six seconds later")
                        .isBefore(clock.instant());
            }
        }
    }

    @Nested
    class WhenTheClockIsAskedToDoWhatAClockDoesNot {

        @Test
        void movingItBackIsRefusedByName() {
            MovingClock clock = MovingClock.standingStillAt(NOON);

            assertThatThrownBy(() -> clock.moveOn(Duration.ofSeconds(-1)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("is negative");
        }

        @Test
        void aClockThatStandsStillReadsTheSameMomentTwice() {
            MovingClock clock = MovingClock.standingStill();

            assertThat(clock.instant()).isEqualTo(clock.instant());
        }

        @Test
        void aWorldThatHasStartedTakesNoClockAnyMore() {
            try (World world = Shop.world()) {
                world.context();

                assertThatThrownBy(() -> world.clock(MovingClock.standingStill()))
                        .isInstanceOf(IllegalStateException.class).hasMessageContaining("world.fresh()");
            }
        }
    }
}
