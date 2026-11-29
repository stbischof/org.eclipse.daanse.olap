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

import org.assertj.core.api.AbstractAssert;
import org.eclipse.daanse.olap.runtime.RuntimeCellCache;

/**
 * What a test says about the cells a context keeps across queries, as in
 * {@code assertThatCache(probe.cellCache()).keepsCells(2)} after a region was flushed.
 */
public final class CellCacheAssert extends AbstractAssert<CellCacheAssert, RuntimeCellCache> {

    private CellCacheAssert(RuntimeCellCache actual) {
        super(actual, CellCacheAssert.class);
    }

    public static CellCacheAssert assertThatCache(RuntimeCellCache cache) {
        return new CellCacheAssert(cache);
    }

    /** The cache holds exactly this many cells, empty ones included. */
    public CellCacheAssert keepsCells(int cells) {
        isNotNull();
        if (actual.size() != cells) {
            failWithMessage("%nExpected the cell cache to keep %s cells, it keeps %s:%n  %s", cells, actual.size(),
                    describe());
        }
        return this;
    }

    /** The cache holds nothing, which is what a flush of everything leaves. */
    public CellCacheAssert keepsNothing() {
        return keepsCells(0);
    }

    /** The cache answered this many cells since it was made. */
    public CellCacheAssert hadHits(long hits) {
        isNotNull();
        if (actual.hits() != hits) {
            failWithMessage("%nExpected %s hits of the cell cache, there were %s:%n  %s", hits, actual.hits(),
                    describe());
        }
        return this;
    }

    /** The cache did not know this many cells since it was made. */
    public CellCacheAssert hadMisses(long misses) {
        isNotNull();
        if (actual.misses() != misses) {
            failWithMessage("%nExpected %s misses of the cell cache, there were %s:%n  %s", misses, actual.misses(),
                    describe());
        }
        return this;
    }

    private String describe() {
        return actual.size() + " cells kept, " + actual.hits() + " hits, " + actual.misses() + " misses";
    }
}
