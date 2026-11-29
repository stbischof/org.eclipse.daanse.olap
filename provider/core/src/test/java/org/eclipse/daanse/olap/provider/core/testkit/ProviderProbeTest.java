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

import org.eclipse.daanse.olap.runtime.CellReading;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.eclipse.daanse.olap.provider.core.testkit.CellCacheAssert.assertThatCache;
import static org.eclipse.daanse.olap.provider.core.testkit.CellSourceAssert.assertThatCells;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.junit.jupiter.api.Test;

/** The probe starts a context without MDX and hands out what the runtime asked its sources. */
class ProviderProbeTest {

    @Test
    void aCellIsNotLoadedOnTheFirstReadAndCarriesItsValueAfterTheLoad() {
        try (ProviderProbe probe = Shop.probe()) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");
            CellReading reading = probe.reading("Sales");

            assertThat(reading.notLoadedOnFirstRead("Amount", berlin)).isTrue();
            assertThat(reading.booked()).isEqualTo(1);
            assertThat(reading.load()).isTrue();
            assertThat(reading.valueAt("Amount", berlin)).isEqualTo(10.0);
            assertThat(reading.misses()).isEqualTo(1);

            assertThatCells(probe.cells()).wasAskedOnce()
                    .askedForMeasures("Amount")
                    .askedForLevels("[Store].[Geo].[City]")
                    .askedWithFilter("[Store].[Geo] in [DE.Berlin]")
                    .deliveredCells(1);
        }
    }

    @Test
    void whatOneReadingFetchedTheNextReadingFindsInTheContext() {
        try (ProviderProbe probe = Shop.probe()) {
            Member jena = probe.member("Sales", "[Store].[DE].[Jena]");
            probe.reading("Sales").valueAt("Amount", jena);
            int asked = probe.cells().fetches().size();

            assertThat(probe.reading("Sales").valueAt("Amount", jena)).isEqualTo(20.0);

            assertThatCells(probe.cells()).wasNotAskedAgainSince(asked);
            assertThatCache(probe.cellCache()).keepsCells(1);
        }
    }

    @Test
    void aReadingWithoutTheContextCacheAsksItsSourceAgain() {
        try (ProviderProbe probe = Shop.probe()) {
            Member paris = probe.member("Sales", "[Store].[FR].[Paris]");
            probe.readingWithoutCache("Sales").valueAt("Amount", paris);

            assertThat(probe.readingWithoutCache("Sales").valueAt("Amount", paris)).isEqualTo(40.0);

            assertThatCells(probe.cells()).wasAskedTimes(2);
            assertThatCache(probe.cellCache()).keepsNothing();
        }
    }

    @Test
    void aSourceThatSaysItsCellsChangedMakesTheNextReadingAskAgain() {
        try (ProviderProbe probe = Shop.probe()) {
            Member jena = probe.member("Sales", "[Store].[DE].[Jena]");
            probe.reading("Sales").valueAt("Amount", jena);
            int asked = probe.cells().fetches().size();

            probe.cells().invalidation().cellsChanged(new CubeRef("Sales"), new CellFilter.All());

            assertThat(probe.reading("Sales").valueAt("Amount", jena)).isEqualTo(20.0);
            assertThatCells(probe.cells()).wasAskedTimes(asked + 1);
        }
    }

    @Test
    void anOptionAfterTheStartIsRefusedWithAWayOut() {
        try (ProviderProbe probe = Shop.probe()) {
            probe.context();

            assertThatIllegalStateException().isThrownBy(() -> probe.maxCachedCells(5))
                    .withMessageContaining("make another one");
        }
    }
}
