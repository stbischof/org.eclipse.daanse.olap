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
package org.eclipse.daanse.olap.runtime;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.concurrent.atomic.AtomicLong;

import org.eclipse.daanse.olap.cache.BoundedCache;

/**
 * The cells a context has fetched, kept across queries. A cell is known by the cube it was read
 * of, its measure and its members. The cube belongs in the key because an element is equal to
 * another of the same unique name, and a unique name does not name its cube: two cubes whose
 * dimension usage and measure carry the same names would otherwise share one cell. An empty cell
 * is remembered as such. The cache is bounded by the number of cells; what falls out is fetched
 * again.
 */
public class RuntimeCellCache {

    /** One cell: the cube it belongs to, a stored measure and one member per hierarchy. */
    record Key(RuntimeCube cube, RuntimeMeasure measure, List<RuntimeMember> coordinate) {
    }

    static final Object EMPTY = new Object();
    private static final long DEFAULT_MAX_CELLS = 1_000_000;

    private final BoundedCache<Key, Object> cells;
    private final AtomicLong hits = new AtomicLong();
    private final AtomicLong misses = new AtomicLong();
    /** Moves whenever something is forgotten, so a reading can tell whether its world still stands. */
    private final AtomicLong generation = new AtomicLong();

    public RuntimeCellCache(long maxCells) {
        this.cells = BoundedCache.ofEntries(maxCells <= 0 ? DEFAULT_MAX_CELLS : maxCells);
    }

    /** The value, {@link #EMPTY} for a known empty cell, {@code null} when the cell is not known. */
    Object get(RuntimeCube cube, RuntimeMeasure measure, List<RuntimeMember> coordinate) {
        Object value = cells.get(new Key(cube, measure, coordinate));
        (value == null ? misses : hits).incrementAndGet();
        return value;
    }

    /**
     * Where what is kept stands right now.
     *
     * <p>A reading takes this before it begins and offers it back when it puts what it read. Anything
     * forgotten in between moves it, and the reading then knows that its value belongs to a world that no
     * longer is.
     */
    public long generation() {
        return generation.get();
    }

    /**
     * Keeps a cell, unless something was forgotten since {@code since}.
     *
     * <p>Checked once before and once after: a forgetting that falls between the two would otherwise sweep
     * past the cell and leave it behind, which is how a forgetting is undone by the very reading it
     * interrupted.
     */
    void put(RuntimeCube cube, RuntimeMeasure measure, List<RuntimeMember> coordinate, Object value,
            long since) {
        if (generation.get() != since) {
            return;
        }
        Key key = new Key(cube, measure, List.copyOf(coordinate));
        cells.put(key, value);
        if (generation.get() != since) {
            cells.remove(key);
        }
    }

    /**
     * Throws away the kept cells of this cube that the test accepts. The test is given the measure and
     * the members of a cell together, because a region names both.
     */
    public void invalidate(RuntimeCube cube, BiPredicate<RuntimeMeasure, List<RuntimeMember>> touches) {
        generation.incrementAndGet();
        cells.execute(entries -> {
            while (entries.hasNext()) {
                Key key = entries.next().getKey();
                if (key.cube() == cube && touches.test(key.measure(), key.coordinate())) {
                    entries.remove();
                }
            }
        });
    }

    /** Forgets the cells of one cube. */
    public void invalidate(RuntimeCube cube) {
        generation.incrementAndGet();
        cells.execute(entries -> {
            while (entries.hasNext()) {
                if (entries.next().getKey().cube() == cube) {
                    entries.remove();
                }
            }
        });
    }

    public void clear() {
        generation.incrementAndGet();
        cells.clear();
    }

    public int size() {
        return cells.size();
    }

    public long hits() {
        return hits.get();
    }

    public long misses() {
        return misses.get();
    }
}
