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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.eclipse.daanse.olap.provider.core.testkit.CellCacheAssert.assertThatCache;
import static org.eclipse.daanse.olap.provider.core.testkit.CellSourceAssert.assertThatCells;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.cache.CacheControl.CellRegion;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.eclipse.daanse.olap.provider.core.testkit.Shop;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * A cell region says what it is made of, and flushing it reaches the cells it names and no others.
 */
class CacheControlRegionsTest {

    /** Three dimensions with two members each, the smallest structure that tells a crossjoin from a union. */
    private static final CatalogDef THREE = Olap.catalog("Regions")
            .cube("Facts", c -> c
                    .dimension("A", d -> d.hierarchy(h -> h.level("L")))
                    .dimension("B", d -> d.hierarchy(h -> h.level("L")))
                    .dimension("C", d -> d.hierarchy(h -> h.level("L")))
                    .measure("Amount"))
            .build();

    /** Two cubes whose dimension usage and measure carry the same names, which the unique names do not tell apart. */
    private static final CatalogDef TWIN = Olap.catalog("Twin")
            .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
            .cube("Sales", c -> c.dimension("Store", "Geo").measure("Amount"))
            .cube("Returns", c -> c.dimension("Store", "Geo").measure("Amount"))
            .build();

    private static ProviderProbe threeDimensions() {
        return ProviderProbe.of(THREE).filledWith(store -> store
                .fact("Facts").at("A", "a1").at("B", "b1").at("C", "c1").value("Amount", 1).add()
                .fact("Facts").at("A", "a2").at("B", "b2").at("C", "c2").value("Amount", 2).add());
    }

    @Test
    void flushingOneCubeLeavesTheCellsOfTheOther() {
        try (ProviderProbe probe = Shop.probe()) {
            CacheControl control = probe.cacheControl();
            probe.reading("Sales").valueAt("Amount", probe.member("Sales", "[Store].[DE].[Berlin]"));
            probe.reading("Returns").valueAt("Credit", probe.member("Returns", "[Store].[DE].[Berlin]"));
            assertThatCache(probe.cellCache()).keepsCells(2);

            control.flush(control.createMeasuresRegion(probe.cube("Sales")));

            assertThatCache(probe.cellCache()).keepsCells(1);
            int done = probe.cells().fetches().size();
            probe.reading("Returns").valueAt("Credit", probe.member("Returns", "[Store].[DE].[Berlin]"));
            assertThatCells(probe.cells()).wasNotAskedAgainSince(done);
            probe.reading("Sales").valueAt("Amount", probe.member("Sales", "[Store].[DE].[Berlin]"));
            assertThatCells(probe.cells()).wasAskedTimes(done + 1);
        }
    }

    private static ProviderProbe twins() {
        return ProviderProbe.of(TWIN).filledWith(store -> store
                .fact("Sales").at("Store", "DE", "Berlin").value("Amount", 10).add()
                .fact("Returns").at("Store", "DE", "Berlin").value("Amount", 1).add());
    }

    @Test
    void twoCubesWithTheSameNamesKeepTheirOwnCells() {
        try (ProviderProbe probe = twins()) {
            probe.reading("Sales").valueAt("Amount", probe.member("Sales", "[Store].[DE].[Berlin]"));

            assertThat(probe.reading("Returns").valueAt("Amount", probe.member("Returns", "[Store].[DE].[Berlin]")))
                    .isEqualTo(1.0);
            assertThatCache(probe.cellCache()).keepsCells(2);
        }
    }

    @Test
    void flushingOneOfTwoCubesWithTheSameNamesLeavesTheCellOfTheOther() {
        try (ProviderProbe probe = twins()) {
            CacheControl control = probe.cacheControl();
            probe.reading("Sales").valueAt("Amount", probe.member("Sales", "[Store].[DE].[Berlin]"));
            probe.reading("Returns").valueAt("Amount", probe.member("Returns", "[Store].[DE].[Berlin]"));

            control.flush(control.createMeasuresRegion(probe.cube("Sales")));

            assertThatCache(probe.cellCache()).keepsCells(1);
            int done = probe.cells().fetches().size();
            assertThat(probe.reading("Returns").valueAt("Amount", probe.member("Returns", "[Store].[DE].[Berlin]")))
                    .isEqualTo(1.0);
            assertThatCells(probe.cells()).wasNotAskedAgainSince(done);
        }
    }

    @Test
    void aRegionOfAMemberCrossedWithTheMeasuresReachesTheCellsOfItsCube() {
        try (ProviderProbe probe = Shop.probe()) {
            CacheControl control = probe.cacheControl();
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");
            probe.reading("Sales").valueAt("Amount", berlin);

            control.flush(control.createCrossjoinRegion(control.createMemberRegion(berlin, true),
                    control.createMeasuresRegion(probe.cube("Sales"))));

            assertThatCache(probe.cellCache()).keepsNothing();
        }
    }

    @Test
    void flushingTheWholeCatalogLeavesNoCellAtAll() {
        try (ProviderProbe probe = Shop.probe()) {
            CacheControl control = probe.cacheControl();
            probe.reading("Sales").valueAt("Amount", probe.member("Sales", "[Store].[DE].[Jena]"));
            probe.reading("Returns").valueAt("Credit", probe.member("Returns", "[Store].[FR].[Paris]"));

            control.flushSchemaCache();

            assertThatCache(probe.cellCache()).keepsNothing();
        }
    }

    @Test
    @Disabled("Soll: jeder Bereich nennt seine Dimensionalitaet in der Reihenfolge der Operanden,"
            + " ein Kreuz aus einem Kreuz ist flach dreistellig."
            + " Ist: ein Bereich ist eine Menge von Cubes, seine Dimensionalitaet sind alle Dimensionen"
            + " dieser Cubes (hier Measures, A, B, C), und createCrossjoinRegion ruft createUnionRegion."
            + " Das ist keine Nachlaessigkeit, sondern eine fehlende Bereichs-Algebra: der Vertrag von"
            + " createUnionRegion verlangt gleiche Dimensionalitaet und der von createCrossjoinRegion das"
            + " Kreuzprodukt, und die relationale Seite fuehrt beides samt Meldungen. Eigene Aufgabe.")
    void everyRegionNamesItsDimensionalityInTheOrderOfItsOperands() {
        try (ProviderProbe probe = threeDimensions()) {
            CacheControl control = probe.cacheControl();
            CellRegion a = control.createMemberRegion(probe.member("Facts", "[A].[a1]"), true);
            CellRegion b = control.createMemberRegion(probe.member("Facts", "[B].[b1]"), true);
            CellRegion c = control.createMemberRegion(probe.member("Facts", "[C].[c1]"), true);

            assertThat(a.getDimensionality()).extracting(Dimension::getName).containsExactly("A");
            assertThat(control.createCrossjoinRegion(b, a).getDimensionality()).extracting(Dimension::getName)
                    .containsExactly("B", "A");
            assertThat(control.createCrossjoinRegion(control.createCrossjoinRegion(a, b), c).getDimensionality())
                    .extracting(Dimension::getName).containsExactly("A", "B", "C");
        }
    }

    @Test
    void aRegionWithoutMeasuresIsRefusedAndTheSameRegionWithThemIsFlushed() {
        try (ProviderProbe probe = threeDimensions()) {
            CacheControl control = probe.cacheControl();
            CellRegion withoutMeasures = control.createMemberRegion(probe.member("Facts", "[A].[a1]"), true);

            assertThatExceptionOfType(IllegalArgumentException.class)
                    .isThrownBy(() -> control.flush(withoutMeasures)).withMessageContaining("measures");

            control.flush(control.createCrossjoinRegion(withoutMeasures,
                    control.createMeasuresRegion(probe.cube("Facts"))));
        }
    }
}
