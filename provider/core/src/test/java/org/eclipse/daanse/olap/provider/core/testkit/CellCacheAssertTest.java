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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.provider.core.testkit.CellCacheAssert.assertThatCache;

import org.junit.jupiter.api.Test;

/** The assert on the kept cells goes red, and its message names what the cache really holds. */
class CellCacheAssertTest {

    @Test
    void theNumberOfKeptCellsIsNamedWithHitsAndMisses() {
        try (ProviderProbe probe = Shop.probe()) {
            probe.reading("Sales").valueAt("Amount", probe.member("Sales", "[Store].[DE].[Berlin]"));

            assertThatThrownBy(() -> assertThatCache(probe.cellCache()).keepsCells(3))
                    .isInstanceOf(AssertionError.class).hasMessageContaining("keep 3 cells, it keeps 1")
                    .hasMessageContaining("1 cells kept, ").hasMessageContaining(" misses");
        }
    }

    @Test
    void aCacheThatStillHoldsSomethingIsNotEmpty() {
        try (ProviderProbe probe = Shop.probe()) {
            probe.reading("Sales").valueAt("Amount", probe.member("Sales", "[Store].[DE].[Jena]"));

            assertThatThrownBy(() -> assertThatCache(probe.cellCache()).keepsNothing())
                    .isInstanceOf(AssertionError.class).hasMessageContaining("keep 0 cells, it keeps 1");
        }
    }

    @Test
    void hitsAndMissesAreNamedApart() {
        try (ProviderProbe probe = Shop.probe()) {
            probe.reading("Sales").valueAt("Amount", probe.member("Sales", "[Store].[FR].[Paris]"));

            assertThatThrownBy(() -> assertThatCache(probe.cellCache()).hadHits(7))
                    .isInstanceOf(AssertionError.class).hasMessageContaining("Expected 7 hits");
            assertThatThrownBy(() -> assertThatCache(probe.cellCache()).hadMisses(0))
                    .isInstanceOf(AssertionError.class).hasMessageContaining("Expected 0 misses");
        }
    }
}
