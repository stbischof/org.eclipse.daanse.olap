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

import java.util.List;

import org.assertj.core.api.AbstractAssert;
import org.eclipse.daanse.olap.provider.core.testkit.RecordingCellSource.Fetch;

/**
 * What a test says about the fetches a cell source was asked for, as in
 * {@code assertThatCells(cells).wasAskedOnce().askedForLevels("[Store].[Geo].[City]")}.
 *
 * <p>A failure names what was expected and lists every fetch that really happened, so that the
 * contract is read without a debugger.
 */
public final class CellSourceAssert extends AbstractAssert<CellSourceAssert, RecordingCellSource> {

    private CellSourceAssert(RecordingCellSource actual) {
        super(actual, CellSourceAssert.class);
    }

    public static CellSourceAssert assertThatCells(RecordingCellSource cells) {
        return new CellSourceAssert(cells);
    }

    /** The source was asked for cells exactly this often. */
    public CellSourceAssert wasAskedTimes(int fetches) {
        isNotNull();
        if (actual.fetches().size() != fetches) {
            failWithMessage("%nExpected the cell source to be asked %s times, it was asked %s times:%n%s", fetches,
                    actual.fetches().size(), actual.describe());
        }
        return this;
    }

    /** The source was asked for cells exactly once. */
    public CellSourceAssert wasAskedOnce() {
        return wasAskedTimes(1);
    }

    /** The source was never asked, which is what a cell answered from the cache looks like. */
    public CellSourceAssert wasNeverAsked() {
        return wasAskedTimes(0);
    }

    /** No fetch was made after the first {@code done} ones, which is what a second run over a cache looks like. */
    public CellSourceAssert wasNotAskedAgainSince(int done) {
        isNotNull();
        List<Fetch> later = actual.fetchesSince(done);
        if (!later.isEmpty()) {
            failWithMessage("%nExpected no fetch after the first %s, but %s followed:%n%s", done, later.size(),
                    actual.describe());
        }
        return this;
    }

    /** The last fetch grouped by exactly these levels, in this order. */
    public CellSourceAssert askedForLevels(String... levels) {
        isNotNull();
        Fetch fetch = lastFetch();
        if (!fetch.levels().equals(List.of(levels))) {
            failWithMessage("%nExpected the last fetch to group by%n  %s%nit grouped by%n  %s%nof:%n%s",
                    List.of(levels), fetch.levels(), actual.describe());
        }
        return this;
    }

    /** The last fetch asked for exactly these measures, in this order. */
    public CellSourceAssert askedForMeasures(String... measures) {
        isNotNull();
        Fetch fetch = lastFetch();
        if (!fetch.measures().equals(List.of(measures))) {
            failWithMessage("%nExpected the last fetch to ask for%n  %s%nit asked for%n  %s%nof:%n%s",
                    List.of(measures), fetch.measures(), actual.describe());
        }
        return this;
    }

    /** The last fetch carried this filter, written as {@link SourceText} writes it. */
    public CellSourceAssert askedWithFilter(String filter) {
        isNotNull();
        Fetch fetch = lastFetch();
        if (!fetch.filter().equals(filter)) {
            failWithMessage("%nExpected the last fetch to filter by%n  %s%nit filtered by%n  %s%nof:%n%s", filter,
                    fetch.filter(), actual.describe());
        }
        return this;
    }

    /** The last fetch handed back this many cells. */
    public CellSourceAssert deliveredCells(int cells) {
        isNotNull();
        Fetch fetch = lastFetch();
        if (fetch.delivered().size() != cells) {
            failWithMessage("%nExpected the last fetch to deliver %s cells, it delivered %s:%n%s%nof:%n%s", cells,
                    fetch.delivered().size(),
                    fetch.delivered().stream().map(RecordingCellSource.Cell::describe).toList(), actual.describe());
        }
        return this;
    }

    private Fetch lastFetch() {
        if (actual.fetches().isEmpty()) {
            failWithMessage("%nExpected a fetch of cells, the source was never asked");
        }
        return actual.lastFetch();
    }
}
