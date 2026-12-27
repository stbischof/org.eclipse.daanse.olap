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
package org.eclipse.daanse.olap.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The memory monitor keeps its listeners sorted by threshold, tells a listener at once when memory is already
 * short, and tells the platform the lowest threshold it needs to watch.
 */
class MemoryMonitorContractTest {

    /** A monitor whose memory the test sets: 1000 bytes at most. */
    static final class Controlled extends AbstractMemoryMonitor {
        long used;
        final List<Long> lowThresholds = new ArrayList<>();

        @Override
        protected Logger getLogger() {
            return LoggerFactory.getLogger(Controlled.class);
        }

        @Override
        public long getMaxMemory() {
            return 1000;
        }

        @Override
        public long getUsedMemory() {
            return used;
        }

        @Override
        protected void notifyNewLowThreshold(long newLowThreshold) {
            lowThresholds.add(newLowThreshold);
        }

        void shortOfMemory(long now) {
            used = now;
            notifyListeners(now, getMaxMemory());
        }
    }

    record Named(String name, List<String> heard) implements MemoryMonitor.Listener {
        @Override
        public void memoryUsageNotification(long usedMemory, long maxMemory) {
            heard.add(name);
        }
    }

    @Test
    void listenersAreKeptByThresholdAndTheLowestIsTold() {
        Controlled monitor = new Controlled();
        List<String> heard = new ArrayList<>();
        monitor.addListener(new Named("fifty", heard), 50);
        monitor.addListener(new Named("thirty", heard), 30);
        monitor.addListener(new Named("seventy", heard), 70);
        assertThat(monitor.getLowThreshold()).isEqualTo(300);
        assertThat(monitor.lowThresholds).containsExactly(500L, 300L);
        monitor.shortOfMemory(900);
        assertThat(heard).as("in threshold order").containsExactly("thirty", "fifty", "seventy");
    }

    @Test
    void aListenerAddedWhenMemoryIsAlreadyShortIsToldAtOnce() {
        Controlled monitor = new Controlled();
        monitor.used = 600;
        List<String> heard = new ArrayList<>();
        monitor.addListener(new Named("half", heard), 50);
        monitor.addListener(new Named("most", heard), 90);
        assertThat(heard).containsExactly("half");
    }

    @Test
    void aListenerMovedAboveAllOthersStaysAndMovesLast() {
        Controlled monitor = new Controlled();
        List<String> heard = new ArrayList<>();
        Named low = new Named("low", heard);
        monitor.addListener(low, 20);
        monitor.addListener(new Named("mid", heard), 50);
        monitor.updateListenerThreshold(low, 80);
        assertThat(monitor.getLowThreshold()).isEqualTo(500);
        monitor.shortOfMemory(990);
        assertThat(heard).containsExactly("mid", "low");
    }

    @Test
    void removingTellsTheRisenLowestThresholdAndRemovingAllTellsMaxValue() {
        Controlled monitor = new Controlled();
        List<String> heard = new ArrayList<>();
        Named low = new Named("low", heard);
        monitor.addListener(low, 20);
        monitor.addListener(new Named("high", heard), 60);
        assertThat(monitor.removeListener(low)).isTrue();
        assertThat(monitor.removeListener(low)).isFalse();
        assertThat(monitor.lowThresholds).endsWith(600L);
        monitor.removeAllListener();
        assertThat(monitor.lowThresholds).endsWith(Long.MAX_VALUE);
        monitor.shortOfMemory(1000);
        assertThat(heard).isEmpty();
    }

    @Test
    void theFauxMonitorAcceptsEverythingAndReportsTheMemoryInUse() {
        FauxMemoryMonitor faux = new FauxMemoryMonitor();
        MemoryMonitor.Listener never = (used, max) -> {
            throw new AssertionError("the faux monitor never tells");
        };
        assertThat(faux.addListener(never, 0)).isTrue();
        assertThat(faux.removeListener(never)).isTrue();
        assertThat(faux.getMaxMemory()).isEqualTo(Runtime.getRuntime().maxMemory());
        Runtime runtime = Runtime.getRuntime();
        long used = faux.getUsedMemory();
        assertThat(used).isPositive().isLessThanOrEqualTo(runtime.totalMemory());
    }
}
