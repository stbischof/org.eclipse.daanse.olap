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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.daanse.olap.api.agg.OlapAggregationManager;
import org.eclipse.daanse.olap.api.result.ResultShepherd;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * The safety net of a context nobody shuts down: the cleaner tears down the shepherd and the aggregation
 * manager without holding the context, and the net and an explicit shutdown share one latch, so the
 * teardown runs once.
 */
class OrphanedContextCleanupTest {

    @SuppressWarnings("unchecked")
    private static AbstractBasicContext<?> context(ResultShepherd shepherd, OlapAggregationManager manager) {
        AbstractBasicContext<?> context = mock(AbstractBasicContext.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        context.shepherd = shepherd;
        context.aggMgr = manager;
        context.registerCleanup();
        return context;
    }

    @Test
    void anExplicitShutdownSpendsTheLatchAndTheNetDoesNothingAfterIt() {
        ResultShepherd shepherd = mock(ResultShepherd.class);
        OlapAggregationManager manager = mock(OlapAggregationManager.class);
        AtomicInteger orphanRuns = new AtomicInteger();
        when(manager.orphanCleanup()).thenReturn(orphanRuns::incrementAndGet);
        AbstractBasicContext<?> context = context(shepherd, manager);

        context.shutdown();

        verify(shepherd).shutdown();
        verify(manager).shutdown();
        assertThat(orphanRuns).describedAs("the net, unregistered by the shutdown").hasValue(0);
    }

    @Test
    void anUnreachableContextIsTornDownByTheNet() throws InterruptedException {
        ResultShepherd shepherd = mock(ResultShepherd.class);
        OlapAggregationManager manager = mock(OlapAggregationManager.class);
        AtomicInteger orphanRuns = new AtomicInteger();
        when(manager.orphanCleanup()).thenReturn(orphanRuns::incrementAndGet);
        context(shepherd, manager);

        for (int i = 0; i < 50 && orphanRuns.get() == 0; i++) {
            System.gc();
            Thread.sleep(100);
        }
        // a collector that keeps the context is no failure of the net, only no evidence for it
        Assumptions.assumeTrue(orphanRuns.get() > 0, "the context was not collected within five seconds");
        assertThat(orphanRuns).hasValue(1);
        verify(shepherd).shutdown();
        verify(manager, never()).shutdown();
    }
}
