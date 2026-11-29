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
package org.eclipse.daanse.olap.provider.core.probe;

import org.eclipse.daanse.olap.runtime.CellReading;
import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.provider.core.testkit.CellCacheAssert.assertThatCache;

import java.time.Instant;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.eclipse.daanse.olap.provider.core.testkit.Shop;
import org.eclipse.daanse.olap.provider.core.testkit.SlowCellSource;
import org.junit.jupiter.api.Test;

/**
 * A query that is cancelled while its cells are being fetched leaves nothing behind, so that the next
 * query over the same context still gets its values.
 */
class CellCacheAfterACancelTest {

    /** A query that is over as soon as the source asks about it. */
    private static final QueryContext CANCELLED = new QueryContext() {
        @Override
        public boolean isCancelled() {
            return true;
        }

        @Override
        public Optional<Instant> deadline() {
            return Optional.empty();
        }
    };

    private static ProviderProbe probeHoldingItsCellsBack(SlowCellSource slow) {
        ProviderProbe probe = Shop.probe();
        return probe.cellsFrom(slow.around(probe.store()));
    }

    @Test
    void theQueryAfterACancelledOneStillGetsItsValues() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (ProviderProbe probe = probeHoldingItsCellsBack(slow)) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");
            CellReading cancelled = probe.reading("Sales", CANCELLED);
            assertThat(cancelled.notLoadedOnFirstRead("Amount", berlin)).isTrue();
            cancelled.load();

            slow.release();

            assertThat(probe.reading("Sales").valueAt("Amount", berlin)).isEqualTo(10.0);
        }
    }

    @Test
    void aCancelledFetchDeliversNoCellAtAll() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (ProviderProbe probe = probeHoldingItsCellsBack(slow)) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");

            CellReading cancelled = probe.reading("Sales", CANCELLED);
            cancelled.notLoadedOnFirstRead("Amount", berlin);
            cancelled.load();

            assertThat(slow.fetchesGivenUp()).isEqualTo(1);
            assertThat(probe.cells().lastFetch().delivered()).isEmpty();
        }
    }

    @Test
    void aCancelledReadingLeavesNoCellInTheCellsKeptAcrossQueries() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (ProviderProbe probe = probeHoldingItsCellsBack(slow)) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");
            CellReading cancelled = probe.reading("Sales", CANCELLED);
            cancelled.notLoadedOnFirstRead("Amount", berlin);

            cancelled.load();

            assertThatCache(probe.cellCache()).keepsNothing();
        }
    }

    @Test
    void withoutTheSharedCacheTheQueryAfterACancelledOneGetsItsValues() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (ProviderProbe probe = probeHoldingItsCellsBack(slow)) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");
            CellReading cancelled = probe.readingWithoutCache("Sales", CANCELLED);
            cancelled.notLoadedOnFirstRead("Amount", berlin);
            cancelled.load();

            slow.release();

            assertThat(probe.readingWithoutCache("Sales").valueAt("Amount", berlin)).isEqualTo(10.0);
        }
    }
}
