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
package org.eclipse.daanse.olap.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

/** A function timed inside itself counts every call and its time once, for the outermost call. */
class QueryTimingNestedTest {

    /** Hands out the moments in the order given, in milliseconds since the epoch. */
    private static InstantSource ticks(long... millis) {
        Deque<Instant> moments = new ArrayDeque<>();
        for (long m : millis) {
            moments.add(Instant.ofEpochMilli(m));
        }
        return moments::removeFirst;
    }

    @Test
    void anInnerCallOfTheSameFunctionIsCountedButNotTimedTwice() {
        QueryTimingImpl timing = new QueryTimingImpl(ticks(0, 10, 25, 40));
        timing.init(true);

        timing.markStart("Sum");
        timing.markStart("Sum");
        timing.markEnd("Sum");
        timing.markEnd("Sum");

        List<String> lines = timing.toString().lines().toList();
        assertThat(lines).contains("Sum invoked 2 times for total of 40ms.  (Avg. 20ms/invocation)");
    }

    @Test
    void aSwitchedOffTimingReadsNoClock() {
        QueryTimingImpl timing = new QueryTimingImpl(ticks());
        timing.init(false);

        timing.markStart("Sum");
        timing.markEnd("Sum");

        assertThat(timing.toString().lines().toList()).containsExactly("Query Timing (Cumulative):");
    }
}
