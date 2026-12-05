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
import java.util.Objects;

import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionEndEvent;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionStartEvent;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultAssert;
import org.eclipse.daanse.olap.testkit.result.ResultAssertions;
import org.opentest4j.AssertionFailedError;

/**
 * Checks on the events one query made a context send, for example
 * {@code assertThatEventsOf(world, mdx).startedAndEndedTheQueryInThatOrder().endedTheQueryAs(State.DONE)}.
 *
 * <p>Every failure prints the events that were sent, one line each with the numbers they carry, so that
 * what is missing can be read off without a debugger.
 */
public final class EventAssert {

    private final List<EventTrace.Sent> sent;
    private final QueryOutcome outcome;

    private EventAssert(List<EventTrace.Sent> sent, QueryOutcome outcome) {
        this.sent = Objects.requireNonNull(sent, "sent");
        this.outcome = outcome;
    }

    /** Runs the query on a world that records its events and checks what that run sent. */
    public static EventAssert assertThatEventsOf(World world, String mdx) {
        EventTrace trace = world.events();
        QueryOutcome[] outcome = new QueryOutcome[1];
        List<EventTrace.Sent> events = trace.during(() -> outcome[0] = world.run(mdx));
        return new EventAssert(events, outcome[0]);
    }

    /** Checks what {@code doing} made the context of a recording world send, and nothing sent before. */
    public static EventAssert assertThatEvents(World world, Runnable doing) {
        return new EventAssert(world.events().during(() -> {
            doing.run();
            return null;
        }), null);
    }

    /** Checks everything the trace has heard since the world started or since it last forgot. */
    public static EventAssert assertThatEvents(EventTrace trace) {
        return new EventAssert(trace.sent(), null);
    }

    /** The events that were sent, in order. */
    public List<EventTrace.Sent> events() {
        return sent;
    }

    /** The checks on the result of the run, for a check that ran the query itself. */
    public ResultAssert result() {
        if (outcome == null) {
            throw new IllegalStateException("These events belong to no run; take assertThatEventsOf(world, mdx)");
        }
        return ResultAssertions.assertThatMdx(outcome);
    }

    /** Exactly these kinds of event were sent, in this order, and nothing else. */
    public EventAssert sentInOrder(Class<?>... kinds) {
        List<String> expected = List.of(kinds).stream().map(Class::getSimpleName).toList();
        List<String> actual = sent.stream().map(EventTrace.Sent::kind).toList();
        if (!expected.equals(actual)) {
            fail("expected the events " + expected + ", the run sent " + actual, expected, actual);
        }
        return this;
    }

    /** This kind of event was sent exactly this many times. */
    public EventAssert sent(Class<?> kind, int times) {
        long actual = countOf(kind);
        if (actual != times) {
            fail("expected " + times + " events of kind " + kind.getSimpleName() + ", the run sent " + actual,
                    times, actual);
        }
        return this;
    }

    /** This kind of event was not sent at all. */
    public EventAssert sentNo(Class<?> kind) {
        return sent(kind, 0);
    }

    /** One query started and ended, the start before the end. */
    public EventAssert startedAndEndedTheQueryInThatOrder() {
        sent(ExecutionStartEvent.class, 1);
        sent(ExecutionEndEvent.class, 1);
        int start = positionOf(ExecutionStartEvent.class);
        int end = positionOf(ExecutionEndEvent.class);
        if (start > end) {
            fail("expected the query to start before it ended, it ended at #" + (end + 1) + " and started at #"
                    + (start + 1), "start before end", "end before start");
        }
        return this;
    }

    /** The one query that ended left off in this state. */
    public EventAssert endedTheQueryAs(Execution.State state) {
        Execution.State actual = theEnd().state();
        if (actual != state) {
            fail("expected the query to end as " + state + ", it ended as " + actual, state, actual);
        }
        return this;
    }

    /** The end of the one query reported this many cells the cell cache did not know. */
    public EventAssert countedMissedCells(int expected) {
        int actual = theEnd().cellCacheMissCount();
        if (actual != expected) {
            fail("expected " + expected + " missed cells at the end of the query, it reported " + actual,
                    expected, actual);
        }
        return this;
    }

    /** The end of the one query reported this many loading phases. */
    public EventAssert countedPhases(int expected) {
        int actual = theEnd().phaseCount();
        if (actual != expected) {
            fail("expected " + expected + " phases at the end of the query, it reported " + actual, expected,
                    actual);
        }
        return this;
    }

    private ExecutionEndEvent theEnd() {
        List<ExecutionEndEvent> ends = sent.stream().map(EventTrace.Sent::event)
                .filter(ExecutionEndEvent.class::isInstance).map(ExecutionEndEvent.class::cast).toList();
        if (ends.size() != 1) {
            fail("expected one query to end, " + ends.size() + " ended", 1, ends.size());
        }
        return ends.get(0);
    }

    private long countOf(Class<?> kind) {
        return sent.stream().filter(one -> kind.isInstance(one.event())).count();
    }

    private int positionOf(Class<?> kind) {
        for (int i = 0; i < sent.size(); i++) {
            if (kind.isInstance(sent.get(i).event())) {
                return i;
            }
        }
        return -1;
    }

    private void fail(String message, Object expected, Object actual) {
        String events = sent.isEmpty() ? "  no events"
                : String.join("\n  ", sent.stream().map(EventTrace.Sent::describe).toList());
        String query = outcome == null ? "" : "\nof " + outcome.mdx();
        throw new AssertionFailedError(message + "\nthe events of the run:\n  " + events + query, expected,
                actual);
    }
}
