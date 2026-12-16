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
package org.eclipse.daanse.olap.util.format;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/**
 * One format is handed to every caller that asks for it, so two threads formatting at once must get
 * what each of them asked for and nothing of the other.
 */
class AFormatIsSharedBetweenThreadsTest {

    private static final int THREADS = 8;
    private static final int ROUNDS = 400;

    @Test
    void aNumberKeepsItsOwnDigitsWhileAnotherThreadFormatsADifferentOne() throws Exception {
        assertEveryThreadSeesItsOwnValue(null, i -> (double) (1_000_000 + i) + 0.62);
    }

    @Test
    void aDecimalKeepsItsOwnDigitsWhileAnotherThreadFormatsADifferentOne() throws Exception {
        assertEveryThreadSeesItsOwnValue("#,##0.00", i -> new BigDecimal(1_000_000 + i).add(new BigDecimal("0.62")));
    }

    private static void assertEveryThreadSeesItsOwnValue(String formatString,
            IntFunction<Object> valueOf) throws Exception {
        Format format = Format.get(formatString, Locale.US);
        String[] alone = new String[THREADS];
        for (int t = 0; t < THREADS; t++) {
            alone[t] = format.format(valueOf.apply(t));
        }

        ExecutorService threads = Executors.newFixedThreadPool(THREADS);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Callable<String>> work = IntStream.range(0, THREADS).<Callable<String>>mapToObj(t -> () -> {
                Object value = valueOf.apply(t);
                start.await();
                for (int round = 0; round < ROUNDS; round++) {
                    String formatted = format.format(value);
                    if (!formatted.equals(alone[t])) {
                        return formatted;
                    }
                }
                return alone[t];
            }).toList();

            List<Future<String>> running = work.stream().map(threads::submit).toList();
            start.countDown();
            for (int t = 0; t < THREADS; t++) {
                assertThat(running.get(t).get()).as("thread %d formatting %s", t, valueOf.apply(t))
                        .isEqualTo(alone[t]);
            }
        } finally {
            threads.shutdownNow();
        }
    }
}
