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


import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.result.CellValue;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.result.NullValue;
import org.eclipse.daanse.olap.api.result.ObjectValue;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/**
 * Reads cells the way a running query reads them — ask, load what was asked for, ask again — without
 * a line of MDX, as in {@code reading.valueAt("Amount", berlin)}.
 *
 * <p>It sits in the package of the runtime because the loading step of {@code SourceCellReader} is
 * the seam a call contract is read at, and that seam is not public.
 */
public final class CellReading {

    private final RuntimeCube cube;
    private final SourceCellReader reader;

    private CellReading(RuntimeCube cube, SourceCellReader reader) {
        this.cube = cube;
        this.reader = reader;
    }

    /** Reads the cells of {@code cube} from {@code source}, keeping what it read in {@code shared}. */
    public static CellReading of(RuntimeCube cube, CellSource source, QueryContext context,
            RuntimeCellCache shared) {
        return new CellReading(cube, new SourceCellReader(cube, source, context, shared));
    }

    /** Reads the cells of {@code cube} from {@code source}, keeping nothing beyond this reading. */
    public static CellReading of(RuntimeCube cube, CellSource source, QueryContext context) {
        return of(cube, source, context, null);
    }

    /** One read, without loading: a cell that is not known yet answers {@link NotLoaded}. */
    public CellValue ask(String measure, Member... members) {
        return reader.get(evaluatorAt(measure, members));
    }

    /**
     * One read through the settled view of the reader: what is known, and empty for what is not -- nothing is
     * booked and the reader does not turn dirty.
     */
    public CellValue askSettled(String measure, Member... members) {
        return reader.settled().get(evaluatorAt(measure, members));
    }

    /** Whether the reader holds cells it has not told the truth about yet. */
    public boolean dirty() {
        return reader.isDirty();
    }

    /** Whether the very first read of this cell answered "not loaded", which books it for the next load. */
    public boolean notLoadedOnFirstRead(String measure, Member... members) {
        return ask(measure, members) == NotLoaded.INSTANCE;
    }

    /** Fetches what was asked for since the last load; whether anything was fetched. */
    public boolean load() {
        return reader.loadPending();
    }

    /**
     * The value of a cell after one round of ask, load and ask again; {@code null} for an empty cell.
     *
     * @throws IllegalStateException when the cell is still not loaded, which no query may see
     */
    public Object valueAt(String measure, Member... members) {
        CellValue value = ask(measure, members);
        if (value == NotLoaded.INSTANCE) {
            load();
            value = ask(measure, members);
        }
        if (value == NotLoaded.INSTANCE) {
            throw new IllegalStateException("The cell " + measure + " at " + names(members)
                    + " is still not loaded after a load");
        }
        return value == NullValue.INSTANCE ? null : ((ObjectValue) value).value();
    }

    /** How many cells were asked for and were not known, over the life of this reading. */
    public int misses() {
        return reader.getMissCount();
    }

    /** How many cells are booked for the next load. */
    public int booked() {
        return reader.pendingCount();
    }

    private Evaluator evaluatorAt(String measure, Member... members) {
        List<Member> coordinate = new ArrayList<>();
        coordinate.add(measure(measure));
        coordinate.addAll(List.of(members));
        Evaluator evaluator = mock(Evaluator.class);
        when(evaluator.getMembers()).thenReturn(coordinate.toArray(new Member[0]));
        return evaluator;
    }

    private Member measure(String name) {
        for (Member measure : cube.getMeasures()) {
            if (measure.getName().equals(name)) {
                return measure;
            }
        }
        throw new IllegalArgumentException("No measure " + name + " in " + cube.getName() + ", there are "
                + cube.getMeasures().stream().map(Member::getName).toList());
    }

    private static List<String> names(Member... members) {
        return List.of(members).stream().map(Member::getUniqueName).toList();
    }
}
