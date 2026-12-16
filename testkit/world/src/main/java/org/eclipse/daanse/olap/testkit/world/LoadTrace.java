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
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.Invalidation;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.runtime.RuntimeCellCache;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;

/**
 * A cell source around another that writes down every fetch the engine makes: which measures at which levels
 * under which filter, and how many cells came back; with the hits and misses of the cell cache of the context
 * it serves, for example {@code World.of(catalog, filling).tracing().trace().fetches()}.
 *
 * <p>The runtime binds the trace the way it binds the source around which it lies, so a traced world still
 * tells its source when what it delivered no longer holds; {@link #invalidation()} is that binding.
 */
public final class LoadTrace implements CellSource, Invalidation.Aware {

    /**
     * One fetch as the engine asked it.
     *
     * @param number    counted from 1 over the life of the trace
     * @param query     the measures, grouped levels and filter
     * @param delivered how many cells the source handed back
     */
    public record Fetch(int number, CellQuery query, int delivered) {

        /** The names of the measures, as {@code "Amount"}. */
        public List<String> measures() {
            return query.measures().stream().map(MeasureRef::measure).toList();
        }

        /** The grouped levels, as {@code "[Store].[Store].[City]"}. */
        public List<String> levels() {
            return query.groupBy().stream().map(LoadTrace::level).toList();
        }

        /** The filter in short, as {@code "[Store].[Store] in [DE]"}, or {@code "all"}. */
        public String filter() {
            return LoadTrace.filter(query.filter());
        }

        /** The fetch in one line, as {@code "#1 Amount by [Store].[Store].[City] where all: 3 cells"}. */
        public String describe() {
            return "#" + number + " " + String.join(", ", measures())
                    + (levels().isEmpty() ? "" : " by " + String.join(", ", levels())) + " where " + filter() + ": "
                    + delivered + " cells";
        }
    }

    /**
     * What one run of a query fetched: its outcome, its fetches and the cell cache hits and misses it caused.
     *
     * @param outcome     the result or the failure of the run
     * @param fetches     the fetches made while it ran, in order
     * @param cacheHits   cells the cell cache answered, {@code -1} when the context keeps no cell cache
     * @param cacheMisses cells the cell cache did not know, {@code -1} when the context keeps no cell cache
     */
    public record Load(QueryOutcome outcome, List<Fetch> fetches, long cacheHits, long cacheMisses) {

        public Load {
            fetches = List.copyOf(fetches);
        }

        /** Every fetch in one line each. */
        public String describe() {
            if (fetches.isEmpty()) {
                return "no fetch; cell cache hits=" + cacheHits + ", misses=" + cacheMisses;
            }
            StringBuilder out = new StringBuilder();
            fetches.forEach(f -> out.append("  ").append(f.describe()).append('\n'));
            return out.append("  cell cache hits=").append(cacheHits).append(", misses=").append(cacheMisses)
                    .toString();
        }
    }

    private final CellSource source;
    private final List<Fetch> fetches = new CopyOnWriteArrayList<>();
    private final AtomicInteger started = new AtomicInteger();
    private volatile RuntimeCellCache cache;
    private volatile Invalidation invalidation;

    private LoadTrace(CellSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    /** A trace of the fetches made to {@code source}. */
    public static LoadTrace around(CellSource source) {
        return new LoadTrace(source);
    }

    /** Reads hits and misses from the cell cache of the context this trace serves; {@code null} for none. */
    public LoadTrace watching(RuntimeCellCache cellCache) {
        this.cache = cellCache;
        return this;
    }

    /** What the runtime bound this trace with, to tell it that members or cells changed. */
    public Invalidation invalidation() {
        Invalidation bound = invalidation;
        if (bound == null) {
            throw new IllegalStateException("The runtime has not bound this trace; start the world first");
        }
        return bound;
    }

    @Override
    public void bind(Invalidation value) {
        this.invalidation = value;
        if (source instanceof Invalidation.Aware aware) {
            aware.bind(value);
        }
    }

    @Override
    public void fetch(CellQuery query, QueryContext context, CellSink sink) {
        started.incrementAndGet();
        AtomicInteger delivered = new AtomicInteger();
        try {
            source.fetch(query, context, (coordinate, measure, value) -> {
                delivered.incrementAndGet();
                sink.cell(coordinate, measure, value);
            });
        } finally {
            synchronized (fetches) {
                fetches.add(new Fetch(fetches.size() + 1, query, delivered.get()));
            }
        }
    }

    /** Every fetch made so far, finished ones only. */
    public List<Fetch> fetches() {
        return List.copyOf(fetches);
    }

    /** How many fetches have begun, those still running included. */
    public int fetchesStarted() {
        return started.get();
    }

    /** Runs the query and keeps what it fetched and what the cell cache answered meanwhile. */
    public Load during(Supplier<QueryOutcome> run) {
        int before = fetches.size();
        long hits = hits();
        long misses = misses();
        QueryOutcome outcome = run.get();
        List<Fetch> all = fetches();
        return new Load(outcome, new ArrayList<>(all.subList(Math.min(before, all.size()), all.size())),
                cache == null ? -1 : hits() - hits, cache == null ? -1 : misses() - misses);
    }

    private long hits() {
        return cache == null ? 0 : cache.hits();
    }

    private long misses() {
        return cache == null ? 0 : cache.misses();
    }

    static String level(LevelRef level) {
        return "[" + level.hierarchy().dimension() + "].[" + level.hierarchy().hierarchy() + "].[" + level.level()
                + "]";
    }

    static String filter(CellFilter filter) {
        return switch (filter) {
        case CellFilter.All all -> "all";
        case CellFilter.In in -> hierarchy(in.hierarchy()) + " in " + members(in.members());
        case CellFilter.NotIn notIn -> hierarchy(notIn.hierarchy()) + " not in " + members(notIn.members());
        case CellFilter.AnyTuple tuples -> "any of " + tuples.tuples().stream().map(LoadTrace::members).toList();
        case CellFilter.And and -> String.join(" and ", and.parts().stream().map(LoadTrace::filter).toList());
        };
    }

    static String hierarchy(HierarchyRef hierarchy) {
        return "[" + hierarchy.dimension() + "].[" + hierarchy.hierarchy() + "]";
    }

    static String members(List<MemberRef> members) {
        return members.stream().map(m -> m.keyPath().stream().map(String::valueOf).reduce((a, b) -> a + "." + b)
                .orElse("")).toList().toString();
    }
}
