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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.core;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicInteger;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.api.monitor.event.UserSpaceEvent;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

/** The default bus logs on DEBUG, builds the text of an event only then, and never throws. */
class LoggingEventBusTest {

    /** An event that counts how often its text is built, and may refuse to build it. */
    record Counted(AtomicInteger texts, boolean breaks) implements UserSpaceEvent {
        @Override
        public String toString() {
            texts.incrementAndGet();
            if (breaks) {
                throw new IllegalStateException("no text");
            }
            return "counted";
        }
    }

    @Test
    void withoutDebugTheTextIsNeverBuilt() {
        Logger logger = mock(Logger.class);
        Counted event = new Counted(new AtomicInteger(), false);

        new LoggingEventBus(logger).accept(event);

        Assertions.assertThat(event.texts()).hasValue(0);
        verify(logger, never()).debug(anyString());
    }

    @Test
    void withDebugTheTextIsLoggedOnce() {
        Logger logger = mock(Logger.class);
        when(logger.isDebugEnabled()).thenReturn(true);
        Counted event = new Counted(new AtomicInteger(), false);

        new LoggingEventBus(logger).accept(event);

        verify(logger).debug("counted");
        Assertions.assertThat(event.texts()).hasValue(1);
    }

    @Test
    void anEventWithoutATextDoesNotBreakTheBus() {
        Logger logger = mock(Logger.class);
        when(logger.isDebugEnabled()).thenReturn(true);

        assertThatCode(() -> new LoggingEventBus(logger).accept(new Counted(new AtomicInteger(), true)))
                .doesNotThrowAnyException();
        verify(logger).warn(anyString(), any(Throwable.class));
    }
}
