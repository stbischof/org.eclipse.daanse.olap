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
package org.eclipse.daanse.olap.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

/** An executor of a context ends its threads, the core's too, once they were idle for the keep-alive time. */
class AnIdleExecutorEndsItsThreadsTest {

    @Test
    void theThreadsOfAnIdleExecutorEnd() throws Exception {
        ExecutorService executor = Util.getExecutorService(4, 4, 1, "idle", null);
        try {
            CountDownLatch started = new CountDownLatch(4);
            CountDownLatch go = new CountDownLatch(1);
            for (int i = 0; i < 4; i++) {
                executor.submit(() -> {
                    started.countDown();
                    go.await();
                    return null;
                });
            }
            assertThat(started.await(10, TimeUnit.SECONDS)).as("four threads at work").isTrue();
            ThreadPoolExecutor pool = (ThreadPoolExecutor) executor;
            assertThat(pool.getPoolSize()).isEqualTo(4);
            go.countDown();
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (pool.getPoolSize() > 0 && System.nanoTime() < until) {
                Thread.sleep(50);
            }
            assertThat(pool.getPoolSize()).as("threads left after a second of idleness and more").isZero();
        } finally {
            executor.shutdownNow();
        }
    }
}
