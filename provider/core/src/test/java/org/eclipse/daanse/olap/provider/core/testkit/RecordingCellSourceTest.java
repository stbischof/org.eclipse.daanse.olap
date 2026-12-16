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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.junit.jupiter.api.Test;

/** What the recording sources write down, and what the prepared ones answer. */
class RecordingCellSourceTest {

    private static final HierarchyRef STORE = new HierarchyRef("Sales", "Store", "Geo");
    private static final MeasureRef AMOUNT = new MeasureRef("Sales", "Amount");
    private static final MemberRef BERLIN = STORE.level("City").member("DE", "Berlin");
    private static final CellQuery ONE_CITY = new CellQuery(new CubeRef("Sales"), List.of(AMOUNT),
            List.of(STORE.level("City")), new CellFilter.In(STORE, List.of(BERLIN)));

    /** A query that is over as soon as it is asked about. */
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

    private static List<Object> deliveredTo(Consumer<CellSink> fetch) {
        List<Object> values = new ArrayList<>();
        fetch.accept((coordinate, measure, value) -> values.add(value));
        return values;
    }

    @Test
    void aFetchIsWrittenDownWithItsMeasuresLevelsFilterAndCells() {
        RecordingCellSource cells = RecordingCellSource
                .around((query, context, sink) -> sink.cell(List.of(BERLIN), AMOUNT, 10.0));

        deliveredTo(sink -> cells.fetch(ONE_CITY, QueryContext.UNBOUNDED, sink));

        RecordingCellSource.Fetch fetch = cells.lastFetch();
        assertThat(fetch.number()).isEqualTo(1);
        assertThat(fetch.measures()).containsExactly("Amount");
        assertThat(fetch.levels()).containsExactly("[Store].[Geo].[City]");
        assertThat(fetch.filter()).isEqualTo("[Store].[Geo] in [DE.Berlin]");
        assertThat(fetch.delivered()).singleElement().extracting(RecordingCellSource.Cell::describe)
                .isEqualTo("[DE.Berlin] Amount=10.0");
        assertThat(cells.describe()).contains("#1 [Amount] by [[Store].[Geo].[City]] where"
                + " [Store].[Geo] in [DE.Berlin]: 1 cells");
    }

    @Test
    void aSourceThatDeliversNothingLeavesEveryAskedCellEmpty() {
        RecordingCellSource cells = RecordingCellSource.answeringNothing();

        assertThat(deliveredTo(sink -> cells.fetch(ONE_CITY, QueryContext.UNBOUNDED, sink))).isEmpty();
        assertThat(cells.fetches()).hasSize(1);
        assertThat(cells.lastFetch().delivered()).isEmpty();
    }

    @Test
    void aSourceMayAnswerMoreThanWasAskedAndSaysSo() {
        RecordingCellSource cells = RecordingCellSource.answeringNothing()
                .alsoDelivering((query, sink) -> {
                    sink.cell(List.of(BERLIN), new MeasureRef("Sales", "Orders"), 1);
                    sink.cell(List.of(STORE.level("City").member("FR", "Paris")), AMOUNT, 40.0);
                });

        assertThat(deliveredTo(sink -> cells.fetch(ONE_CITY, QueryContext.UNBOUNDED, sink)))
                .containsExactly(1, 40.0);
        assertThat(cells.lastFetch().delivered()).extracting(RecordingCellSource.Cell::describe)
                .containsExactly("[DE.Berlin] Orders=1", "[FR.Paris] Amount=40.0");
    }

    @Test
    void aSourceThatIsDownFailsEveryFetchWithItsOwnMessage() {
        FailingCellSource cells = FailingCellSource.saying("the warehouse is unreachable");

        assertThatIllegalStateException()
                .isThrownBy(() -> cells.fetch(ONE_CITY, QueryContext.UNBOUNDED, (c, m, v) -> {
                }))
                .withMessage("the warehouse is unreachable");
        assertThat(cells.fetchesFailed()).isEqualTo(1);
    }

    @Test
    void aHeldBackFetchGivesUpWithoutCellsWhenItsQueryIsCancelled() {
        SlowCellSource cells = SlowCellSource.holdingBack()
                .around((query, context, sink) -> sink.cell(List.of(BERLIN), AMOUNT, 10.0));

        assertThat(deliveredTo(sink -> cells.fetch(ONE_CITY, CANCELLED, sink))).isEmpty();
        assertThat(cells.fetchesStarted()).isEqualTo(1);
        assertThat(cells.fetchesGivenUp()).isEqualTo(1);
    }

    @Test
    void aReleasedFetchHandsOutTheCellsOfItsSource() throws InterruptedException {
        SlowCellSource cells = SlowCellSource.holdingBack()
                .around((query, context, sink) -> sink.cell(List.of(BERLIN), AMOUNT, 10.0));
        cells.release();

        assertThat(deliveredTo(sink -> cells.fetch(ONE_CITY, QueryContext.UNBOUNDED, sink)))
                .containsExactly(10.0);
        assertThat(cells.awaitFetch(Duration.ofSeconds(1))).isTrue();
        assertThat(cells.fetchesGivenUp()).isZero();
    }

    @Test
    void aSourceThatWasNeverAskedSaysSoInsteadOfAnsweringNothing() {
        RecordingCellSource cells = RecordingCellSource.answeringNothing();

        assertThat(cells.describe()).isEqualTo("  no fetch of cells");
        assertThatIllegalStateException().isThrownBy(cells::lastFetch)
                .withMessageContaining("never asked for cells");
    }
}
