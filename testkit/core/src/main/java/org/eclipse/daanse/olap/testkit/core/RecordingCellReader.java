/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.CellReader;
import org.eclipse.daanse.olap.api.result.CellValue;
import org.eclipse.daanse.olap.api.result.NotLoaded;

/**
 * A cell reader that answers from declared cells or a function of the context and records every
 * read, for example {@code RecordingCellReader.empty().cell(5.0, geo.member("A"), amount)}.
 */
public final class RecordingCellReader implements CellReader {

    private final Map<List<Member>, Object> cells = new LinkedHashMap<>();
    private final Function<List<Member>, Object> computed;
    private final List<List<Member>> reads = Collections.synchronizedList(new ArrayList<>());
    private final Set<List<Member>> seen = new HashSet<>();
    private boolean notLoadedOnFirstRead;
    private boolean dirty;
    private int missCount;

    private RecordingCellReader(Function<List<Member>, Object> computed) {
        this.computed = computed;
    }

    /**
     * @return a reader whose cells are all empty until declared with {@link #cell(Object, Member...)}
     */
    public static RecordingCellReader empty() {
        return new RecordingCellReader(context -> null);
    }

    /**
     * @return a reader that computes each value from the members of the context
     */
    public static RecordingCellReader computing(Function<List<Member>, Object> values) {
        return new RecordingCellReader(values);
    }

    /**
     * Declares a value for every context that contains all the given members; a {@link Throwable}
     * becomes an error cell, and the first matching declaration wins.
     */
    public RecordingCellReader cell(Object value, Member... coordinate) {
        cells.put(List.of(coordinate), value);
        return this;
    }

    /**
     * Makes the first read of each context answer {@link NotLoaded} and count as a miss.
     */
    public RecordingCellReader notLoadedOnFirstRead() {
        this.notLoadedOnFirstRead = true;
        return this;
    }

    /**
     * Makes {@link #isDirty()} answer true.
     */
    public RecordingCellReader dirty() {
        this.dirty = true;
        return this;
    }

    /**
     * @return the context of every read so far, oldest first
     */
    public List<List<Member>> reads() {
        synchronized (reads) {
            return List.copyOf(reads);
        }
    }

    /**
     * @return how many reads happened so far
     */
    public int readCount() {
        return reads.size();
    }

    @Override
    public synchronized CellValue get(Evaluator evaluator) {
        List<Member> context = Collections.unmodifiableList(new ArrayList<>(Arrays.asList(evaluator.getMembers())));
        reads.add(context);
        if (notLoadedOnFirstRead && seen.add(context)) {
            missCount++;
            return NotLoaded.INSTANCE;
        }
        return CellValue.fromLegacyValue(valueAt(context));
    }

    private Object valueAt(List<Member> context) {
        for (Map.Entry<List<Member>, Object> cell : cells.entrySet()) {
            if (context.containsAll(cell.getKey())) {
                return cell.getValue();
            }
        }
        return computed.apply(context);
    }

    @Override
    public synchronized int getMissCount() {
        return missCount;
    }

    @Override
    public boolean isDirty() {
        return dirty;
    }

    @Override
    public String toString() {
        return "RecordingCellReader" + reads();
    }
}
