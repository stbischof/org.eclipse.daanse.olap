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
package org.eclipse.daanse.olap.provider.core.testkit;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.Invalidation;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/**
 * A cell source that writes down every fetch it is asked for and the cells it hands back, answering
 * from another source or from nothing, as in
 * {@code RecordingCellSource.around(store).alsoDelivering((query, sink) -> sink.cell(..))}.
 *
 * <p>What it wrote down is what a call contract is read from: which measures at which levels under
 * which filter, in which order, and how often.
 */
public final class RecordingCellSource implements CellSource, Invalidation.Aware {

    /** One cell as the source handed it back. */
    public record Cell(List<MemberRef> coordinate, MeasureRef measure, Object value) {

        /** The cell in one line, as {@code "[DE.Berlin] Amount=10.0"}. */
        public String describe() {
            return SourceText.of(coordinate) + " " + measure.measure() + "=" + value;
        }
    }

    /**
     * One fetch as the runtime asked it.
     *
     * @param number    counted from 1 over the life of this source
     * @param query     the measures, the grouped levels and the filter
     * @param delivered the cells that went to the sink, in the order they went
     */
    public record Fetch(int number, CellQuery query, List<Cell> delivered) {

        public Fetch {
            delivered = List.copyOf(delivered);
        }

        /** The names of the measures, as {@code ["Amount"]}. */
        public List<String> measures() {
            return query.measures().stream().map(MeasureRef::measure).toList();
        }

        /** The grouped levels, as {@code ["[Store].[Geo].[City]"]}. */
        public List<String> levels() {
            return query.groupBy().stream().map(SourceText::of).toList();
        }

        /** The filter in short, as {@code "[Store].[Geo] in [DE]"}. */
        public String filter() {
            return SourceText.of(query.filter());
        }

        /** The fetch in one line, as {@code "#1 [Amount] by [[Store].[Geo].[City]] where all: 2 cells"}. */
        public String describe() {
            return "#" + number + " " + measures() + " by " + levels() + " where " + filter() + ": "
                    + delivered.size() + " cells";
        }
    }

    /** What a source hands out beyond the cells of its delegate. */
    @FunctionalInterface
    public interface Extra {

        void deliver(CellQuery query, CellSink sink);
    }

    private final CellSource source;
    private final List<Fetch> fetches = new CopyOnWriteArrayList<>();
    private Extra extra;
    private volatile Invalidation invalidation;

    private RecordingCellSource(CellSource source) {
        this.source = source;
    }

    /** Writes down what is asked and takes the cells from {@code source}. */
    public static RecordingCellSource around(CellSource source) {
        return new RecordingCellSource(Objects.requireNonNull(source, "source"));
    }

    /** Writes down what is asked and delivers nothing, so that every asked cell stays empty. */
    public static RecordingCellSource answeringNothing() {
        return new RecordingCellSource(null);
    }

    /**
     * Hands out these cells on top of the ones its source has, which is how a source that answers more
     * than was asked is written down: further measures, longer coordinates, members nobody asked for.
     */
    public RecordingCellSource alsoDelivering(Extra more) {
        this.extra = Objects.requireNonNull(more, "more");
        return this;
    }

    @Override
    public void fetch(CellQuery query, QueryContext context, CellSink sink) {
        List<Cell> delivered = new ArrayList<>();
        CellSink writing = (coordinate, measure, value) -> {
            delivered.add(new Cell(List.copyOf(coordinate), measure, value));
            sink.cell(coordinate, measure, value);
        };
        try {
            if (source != null) {
                source.fetch(query, context, writing);
            }
            if (extra != null) {
                extra.deliver(query, writing);
            }
        } finally {
            synchronized (fetches) {
                fetches.add(new Fetch(fetches.size() + 1, query, delivered));
            }
        }
    }

    /** Every fetch that has finished, in the order it was asked. */
    public List<Fetch> fetches() {
        return List.copyOf(fetches);
    }

    /** The fetches after the first {@code done} ones, in order. */
    public List<Fetch> fetchesSince(int done) {
        List<Fetch> all = fetches();
        return List.copyOf(all.subList(Math.min(done, all.size()), all.size()));
    }

    /** The last fetch; fails when nothing was asked. */
    public Fetch lastFetch() {
        List<Fetch> all = fetches();
        if (all.isEmpty()) {
            throw new IllegalStateException("The source was never asked for cells");
        }
        return all.get(all.size() - 1);
    }

    /** Every fetch in one line each, for a message that shows what really happened. */
    public String describe() {
        List<Fetch> all = fetches();
        if (all.isEmpty()) {
            return "  no fetch of cells";
        }
        StringBuilder out = new StringBuilder();
        all.forEach(fetch -> out.append("  ").append(fetch.describe()).append('\n'));
        return out.toString();
    }

    /** What the runtime bound this source with, to say that what it delivered no longer holds. */
    public Invalidation invalidation() {
        Invalidation bound = invalidation;
        if (bound == null) {
            throw new IllegalStateException("The runtime has not bound this source; start the probe first");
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
}
