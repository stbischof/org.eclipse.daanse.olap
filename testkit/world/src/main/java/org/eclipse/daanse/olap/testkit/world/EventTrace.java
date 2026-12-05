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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.monitor.EventBus;
import org.eclipse.daanse.olap.api.monitor.event.ConnectionEndEvent;
import org.eclipse.daanse.olap.api.monitor.event.ConnectionStartEvent;
import org.eclipse.daanse.olap.api.monitor.event.Event;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionEndEvent;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionPhaseEvent;
import org.eclipse.daanse.olap.api.monitor.event.ExecutionStartEvent;
import org.eclipse.daanse.olap.api.monitor.event.MdxStatementEndEvent;
import org.eclipse.daanse.olap.api.monitor.event.MdxStatementStartEvent;

/**
 * An event bus that writes down every event a context sends it, so that a test can read what a query
 * announced, for example {@code World.of(catalog, filling).recordingEvents().events().sent()}.
 *
 * <p>A context sends the opening of a connection, the start and the end of an execution and the closing
 * of a statement; what it never sends is not written down here either.
 */
public final class EventTrace implements EventBus {

    /**
     * One event as the context sent it.
     *
     * @param number counted from 1 over the life of the trace
     * @param event  the event itself
     */
    public record Sent(int number, Event event) {

        /** The kind of event, as {@code "ExecutionStartEvent"}. */
        public String kind() {
            return event.getClass().getSimpleName();
        }

        /** The event in one line, with the numbers it carries. */
        public String describe() {
            return "#" + number + " " + kind() + detail();
        }

        private String detail() {
            if (event instanceof ExecutionStartEvent start) {
                return " " + String.valueOf(start.mdx()).replace('\n', ' ');
            }
            if (event instanceof ExecutionEndEvent end) {
                return " state=" + end.state() + ", phases=" + end.phaseCount() + ", cells hit="
                        + end.cellCacheHitCount() + " missed=" + end.cellCacheMissCount() + " pending="
                        + end.cellCachePendingCount() + ", expressions hit=" + end.expCacheHitCount()
                        + " missed=" + end.expCacheMissCount();
            }
            if (event instanceof ExecutionPhaseEvent phase) {
                return " phase=" + phase.phase();
            }
            if (event instanceof ConnectionStartEvent start) {
                return " connection=" + start.connectionEventCommon().connectionId();
            }
            if (event instanceof ConnectionEndEvent end) {
                return " connection=" + end.connectionEventCommon().connectionId();
            }
            if (event instanceof MdxStatementStartEvent start) {
                return " statement=" + start.mdxStatementEventCommon().mdxStatementId();
            }
            if (event instanceof MdxStatementEndEvent end) {
                return " statement=" + end.mdxStatementEventCommon().mdxStatementId();
            }
            return "";
        }
    }

    private final List<Event> events = new CopyOnWriteArrayList<>();

    private EventTrace() {
    }

    /** A trace that has heard nothing yet. */
    public static EventTrace recording() {
        return new EventTrace();
    }

    @Override
    public void accept(Event event) {
        events.add(event);
    }

    /** Everything the context sent since the start, in the order it sent it. */
    public List<Sent> sent() {
        return numbered(0);
    }

    /** Everything {@code run} made the context send, in the order it sent it. */
    public List<Sent> during(Supplier<?> run) {
        int before = events.size();
        run.get();
        return numbered(before);
    }

    /** Forgets what was heard so far; the numbering starts at one again. */
    public void forget() {
        events.clear();
    }

    /** Every event in one line each, headed by the kinds in order. */
    public String describe() {
        List<Sent> all = sent();
        if (all.isEmpty()) {
            return "no events";
        }
        return all.stream().map(Sent::describe).collect(Collectors.joining("\n  ", "  ", ""));
    }

    private List<Sent> numbered(int from) {
        List<Sent> out = new ArrayList<>();
        List<Event> all = List.copyOf(events);
        for (int i = from; i < all.size(); i++) {
            out.add(new Sent(i - from + 1, all.get(i)));
        }
        return List.copyOf(out);
    }
}
