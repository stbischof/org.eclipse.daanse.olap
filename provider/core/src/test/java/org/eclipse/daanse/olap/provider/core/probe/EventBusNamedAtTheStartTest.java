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
package org.eclipse.daanse.olap.provider.core.probe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.eclipse.daanse.olap.api.monitor.EventBus;
import org.eclipse.daanse.olap.api.monitor.event.ConnectionStartEvent;
import org.eclipse.daanse.olap.api.monitor.event.Event;
import org.eclipse.daanse.olap.api.monitor.event.UserSpaceEvent;
import org.eclipse.daanse.olap.core.LoggingEventBus;
import org.eclipse.daanse.olap.provider.core.OlapProvider;
import org.eclipse.daanse.olap.provider.core.ProviderContext;
import org.eclipse.daanse.olap.provider.core.testkit.Shop;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** The bus a context sends its events to is the one the start names, and the log otherwise. */
class EventBusNamedAtTheStartTest {

    /** An event of the embedding application, beside the engine's own. */
    record Hello(String text) implements UserSpaceEvent {
    }

    private static final class CollectingBus implements EventBus {

        private final List<Event> events = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void accept(Event event) {
            events.add(event);
        }

        List<String> kinds() {
            return events.stream().map(event -> event.getClass().getSimpleName()).toList();
        }
    }

    private static OlapProvider.Starter shop() {
        MemoryStore store = MemoryStore.of(Shop.CATALOG).declareMembersFromFacts();
        Shop.facts(store);
        return OlapProvider.context(Shop.CATALOG).members(store).cells(store);
    }

    @Nested
    class WhenTheStartNamesABus {

        @Test
        void theContextHandsOutThatBusAndNoOther() {
            CollectingBus bus = new CollectingBus();
            try (ProviderContext context = shop().events(bus).start()) {
                assertThat(context.getMonitor()).isSameAs(bus);
            }
        }

        @Test
        void everyConnectionThatOpensIsAnnouncedOnIt() {
            CollectingBus bus = new CollectingBus();
            try (ProviderContext context = shop().events(bus).start()) {
                context.getConnectionWithDefaultRole();
                context.getConnectionWithDefaultRole();

                assertThat(bus.kinds()).describedAs("the events of two connections that opened")
                        .containsExactly(ConnectionStartEvent.class.getSimpleName(),
                                ConnectionStartEvent.class.getSimpleName());
            }
        }

        @Test
        void anEventOfTheUserPassesThroughUnchanged() {
            CollectingBus bus = new CollectingBus();
            try (ProviderContext context = shop().events(bus).start()) {
                Hello hello = new Hello("x");
                context.getMonitor().accept(hello);

                assertThat(bus.events).containsExactly(hello);
            }
        }

        @Test
        void aBusThatCollectsNothingSeesNothingBeforeTheFirstConnection() {
            CollectingBus bus = new CollectingBus();
            try (ProviderContext context = shop().events(bus).start()) {
                assertThat(context).isNotNull();
                assertThat(bus.kinds()).describedAs("the events of a context nobody connected to yet").isEmpty();
            }
        }
    }

    @Nested
    class WhenTheStartNamesNoBus {

        @Test
        void theContextStillHasOneAndConnectingDoesNotFail() {
            try (ProviderContext context = shop().start()) {
                assertThat(context.getMonitor()).describedAs("the bus of a context started without one")
                        .isInstanceOf(LoggingEventBus.class);

                assertThat(context.getConnectionWithDefaultRole()).isNotNull();
            }
        }
    }
}
