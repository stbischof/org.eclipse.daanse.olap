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
import static org.eclipse.daanse.olap.testkit.world.EventAssert.assertThatEvents;
import static org.eclipse.daanse.olap.testkit.world.EventAssert.assertThatEventsOf;

import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.monitor.event.ConnectionEndEvent;
import org.eclipse.daanse.olap.api.monitor.event.ConnectionStartEvent;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionEndEvent;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionPhaseEvent;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionStartEvent;
import org.eclipse.daanse.olap.api.monitor.event.MdxStatementEndEvent;
import org.eclipse.daanse.olap.api.monitor.event.MdxStatementStartEvent;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

/** The trace writes down what a context sends, and the checks on it name what is missing. */
class EventTraceTest {

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";

    private static World recording() {
        return Shop.world().recordingEvents();
    }

    @Nested
    class WhenAQueryRunsOverARecordingWorld {

        @Test
        void theConnectionTheQueryAndTheStatementAreSentInThatOrder() {
            try (World world = recording()) {
                assertThatEventsOf(world, TOTAL).sentInOrder(ConnectionStartEvent.class, MdxStatementStartEvent.class,
                        ExecutionStartEvent.class, ExecutionPhaseEvent.class, ExecutionEndEvent.class,
                        MdxStatementEndEvent.class);
            }
        }

        @Test
        void theQueryEndsAsDoneAndReportsTheCellsItMissed() {
            try (World world = recording()) {
                assertThatEventsOf(world, TOTAL).startedAndEndedTheQueryInThatOrder()
                        .endedTheQueryAs(Execution.State.DONE).countedMissedCells(1).countedPhases(1)
                        .result().values(70);
            }
        }

        @Test
        void theStartCarriesTheQueryAndTheEndItsCounters() {
            try (World world = recording()) {
                EventAssert events = assertThatEventsOf(world, TOTAL);

                assertThat(events.events()).extracting(EventTrace.Sent::describe)
                        .anySatisfy(line -> assertThat(line).contains("ExecutionStartEvent", "[Sales]"))
                        .anySatisfy(line -> assertThat(line).contains("ExecutionEndEvent", "state=DONE",
                                "missed=1"));
            }
        }

        @Test
        void whatOneActionSendsIsToldApartFromWhatTheStartSent() {
            try (World world = recording()) {
                world.run(TOTAL);

                assertThatEvents(world, world::connection).sentInOrder(ConnectionStartEvent.class);
            }
        }

        @Test
        void aSecondRunIsCountedOnItsOwn() {
            try (World world = recording()) {
                assertThatEventsOf(world, TOTAL).countedMissedCells(1);

                assertThatEventsOf(world, TOTAL).sent(ExecutionEndEvent.class, 1).countedMissedCells(0);
            }
        }
    }

    @Nested
    class WhenTheCellsAreKnownAlready {

        @Test
        void aRunThatFindsEveryCellSendsNoPhase() {
            // the first run fetches in one phase; the second finds the cell and has none
            try (World world = recording()) {
                assertThatEventsOf(world, TOTAL).sent(ExecutionPhaseEvent.class, 1);
                assertThatEventsOf(world, TOTAL).sentNo(ExecutionPhaseEvent.class);
            }
        }
    }

    @Nested
    class WhenWhatWasSentDiffersFromWhatWasExpected {

        @Test
        void theFailureNamesTheEventsThatWereSent() {
            try (World world = recording()) {
                assertThatThrownBy(() -> assertThatEventsOf(world, TOTAL).sentNo(ExecutionEndEvent.class))
                        .isInstanceOf(AssertionFailedError.class)
                        .hasMessageContaining("expected 0 events of kind ExecutionEndEvent")
                        .hasMessageContaining("#5 ExecutionEndEvent state=DONE");
            }
        }

        @Test
        void aQueryThatEndedInAnotherStateIsNamedWithBothStates() {
            try (World world = recording()) {
                assertThatThrownBy(() -> assertThatEventsOf(world, TOTAL)
                        .endedTheQueryAs(Execution.State.CANCELED)).isInstanceOf(AssertionFailedError.class)
                                .hasMessageContaining("expected the query to end as CANCELED, it ended as DONE");
            }
        }
    }

    @Nested
    class WhenTheTraceForgetsWhatItHeard {

        @Test
        void theNumberingStartsAtOneAgain() {
            try (World world = recording()) {
                world.run(TOTAL);
                world.events().forget();

                world.connection();

                assertThatEvents(world.events()).sentInOrder(ConnectionStartEvent.class);
                assertThat(world.events().describe()).contains("#1 ConnectionStartEvent connection=");
            }
        }

        @Test
        void aTraceThatHeardNothingSaysSo() {
            assertThat(EventTrace.recording().describe()).isEqualTo("no events");
        }
    }

    @Nested
    class WhenTheWorldDoesNotRecord {

        @Test
        void askingForItsEventsSaysHowToTurnRecordingOn() {
            try (World world = Shop.world()) {
                assertThatThrownBy(world::events).isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("recordingEvents()");
            }
        }
    }
}
