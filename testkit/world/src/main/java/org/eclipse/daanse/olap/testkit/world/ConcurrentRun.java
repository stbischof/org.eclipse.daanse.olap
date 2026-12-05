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

import java.util.List;

import org.eclipse.daanse.olap.testkit.world.ConcurrentQueries.Deviation;
import org.opentest4j.AssertionFailedError;

/**
 * What a run of {@link ConcurrentQueries} did: how many executions it made and which of them disagreed with the
 * expectation, threw or stayed in a deadlock, as in {@code run.allAgree()}.
 */
public final class ConcurrentRun {

    private final int threads;
    private final int executions;
    private final List<Deviation> deviations;
    private final List<String> deadlocked;

    ConcurrentRun(int threads, int executions, List<Deviation> deviations, List<String> deadlocked) {
        this.threads = threads;
        this.executions = executions;
        this.deviations = List.copyOf(deviations);
        this.deadlocked = List.copyOf(deadlocked);
    }

    /** How many queries the threads ran altogether. */
    public int executions() {
        return executions;
    }

    /** Every execution that did not hold its expectation or threw, in the order they were written down. */
    public List<Deviation> deviations() {
        return deviations;
    }

    /** The threads that were still stuck when the run gave up waiting, empty when all of them ended. */
    public List<String> deadlockedThreads() {
        return deadlocked;
    }

    /** Fails unless every execution held its expectation, no thread threw and none stayed stuck. */
    public ConcurrentRun allAgree() {
        if (deviations.isEmpty() && deadlocked.isEmpty()) {
            return this;
        }
        throw new AssertionFailedError(describe());
    }

    /** Fails unless at least this many queries ran, so an empty run cannot pass for a green one. */
    public ConcurrentRun ranAtLeast(int expected) {
        if (executions < expected) {
            throw new AssertionFailedError("expected at least " + expected + " executions, " + threads
                    + " threads made " + executions);
        }
        return this;
    }

    /** The run as a table: the numbers, then a line per deviation and per stuck thread. */
    public String describe() {
        StringBuilder out = new StringBuilder(threads + " threads, " + executions + " executions, "
                + deviations.size() + " deviations, " + deadlocked.size() + " stuck threads");
        if (!deviations.isEmpty()) {
            out.append('\n').append("thread | round | query | expected and actual");
            deviations.forEach(deviation -> out.append('\n').append(deviation.describe()));
        }
        deadlocked.forEach(thread -> out.append('\n').append("still stuck: ").append(thread));
        return out.toString();
    }

    @Override
    public String toString() {
        return describe();
    }
}
