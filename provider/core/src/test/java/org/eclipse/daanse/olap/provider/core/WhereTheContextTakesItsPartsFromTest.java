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
package org.eclipse.daanse.olap.provider.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.WritebackSink;
import org.junit.jupiter.api.Test;

/**
 * Where a started context takes its drill-through source and its writeback sink from: set on the starter, else from
 * the cell source when it offers one, else none.
 */
class WhereTheContextTakesItsPartsFromTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop").cube("Sales", c -> c.measure("Amount")).build();

    @Test
    void aPartSetOnTheStarterWinsOverTheOneTheCellSourceOffers() {
        CellSource cells = mock(CellSource.class,
                withSettings().extraInterfaces(DrillThroughSource.class, WritebackSink.class));
        DrillThroughSource drill = mock(DrillThroughSource.class);
        WritebackSink sink = mock(WritebackSink.class);
        try (ProviderContext context = OlapProvider.context(CATALOG).members(mock(MemberSource.class)).cells(cells)
                .drillThrough(drill).writeback(sink).start()) {
            assertThat(context.drillThroughSource()).isSameAs(drill);
            assertThat(context.writebackSink()).isSameAs(sink);
        }
    }

    @Test
    void withoutOneTheCellSourceThatOffersItGivesIt() {
        CellSource cells = mock(CellSource.class,
                withSettings().extraInterfaces(DrillThroughSource.class, WritebackSink.class));
        try (ProviderContext context = OlapProvider.context(CATALOG).members(mock(MemberSource.class)).cells(cells)
                .start()) {
            assertThat(context.drillThroughSource()).isSameAs(cells);
            assertThat(context.writebackSink()).isSameAs(cells);
        }
    }

    @Test
    void aCellSourceThatOffersNothingLeavesBothEmpty() {
        try (ProviderContext context = OlapProvider.context(CATALOG).members(mock(MemberSource.class))
                .cells(mock(CellSource.class)).start()) {
            assertThat(context.drillThroughSource()).isNull();
            assertThat(context.writebackSink()).isNull();
        }
    }
}
