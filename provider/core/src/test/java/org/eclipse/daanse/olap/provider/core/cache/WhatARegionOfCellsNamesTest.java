/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.provider.core.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.cache.CacheControl;

import java.util.List;
import org.eclipse.daanse.olap.api.cache.CacheControl.CellRegion;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.junit.jupiter.api.Test;

/**
 * What a region of cells names, and which regions cannot be built at all.
 *
 * <p>A region says which dimensions it is over, in the order they were named. That order is what lets a
 * crossing know whether two regions overlap, so it is part of the region and not a detail of it. Two
 * regions over the same dimension cannot be crossed -- a cell would have to lie in two places of one
 * dimension at once -- and two regions over different dimensions cannot be united, because the union would
 * have no dimensionality of its own.
 */
class WhatARegionOfCellsNamesTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year")
                            .level("Quarter")))
                    .dimension("Kind", d -> d.hierarchy(h -> h.allMember("All Kind").level("Sort")))
                    .measure("Amount"))
            .build();

    /**
     * A probe over this catalog. The members are declared rather than drawn from facts, because a region
     * names members and none of these cases reads a cell.
     */
    private static ProviderProbe probe() {
        return ProviderProbe.of(CATALOG).filledWith(store -> {
            store.members("Geo").add("A", "A1").add("A", "A2").add("B", "B1");
            store.members("Time").add("2024", "Q1").add("2024", "Q2").add("2024", "Q3");
            store.members("Kind").add("X").add("Y");
        });
    }

    private static List<String> namesOf(CellRegion region) {
        return region.getDimensionality().stream().map(Dimension::getName).toList();
    }

    /** A region over one member is over that member's dimension, and over nothing else. */
    @Test
    void aRegionOverOneMemberIsOverItsDimension() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();

            assertThat(namesOf(control.createMemberRegion(probe.member("[Geo].[Geo].[A]"), true)))
                    .containsExactly("Geo");
        }
    }

    /** A crossing is over the dimensions of its parts, in the order the parts were named. */
    @Test
    void aCrossingKeepsTheOrderItWasNamedIn() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            CellRegion geo = control.createMemberRegion(probe.member("[Geo].[Geo].[A]"), true);
            CellRegion time = control.createMemberRegion(probe.member("[Time].[Time].[2024]"), true);

            assertThat(namesOf(control.createCrossjoinRegion(geo, time))).containsExactly("Geo", "Time");
            assertThat(namesOf(control.createCrossjoinRegion(time, geo))).containsExactly("Time", "Geo");
        }
    }

    /** A crossing of a crossing lies flat: three dimensions, however the three were grouped. */
    @Test
    void aCrossingOfACrossingLiesFlat() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            CellRegion geo = control.createMemberRegion(probe.member("[Geo].[Geo].[A]"), true);
            CellRegion time = control.createMemberRegion(probe.member("[Time].[Time].[2024]"), true);
            CellRegion kind = control.createMemberRegion(probe.member("[Kind].[Kind].[X]"), true);

            CellRegion nested = control.createCrossjoinRegion(control.createCrossjoinRegion(geo, time), kind);

            assertThat(namesOf(nested)).containsExactly("Geo", "Time", "Kind");
            assertThat(namesOf(control.createCrossjoinRegion(geo, time, kind))).isEqualTo(namesOf(nested));
        }
    }

    /** A range between two members is over their dimension, and so is one with only a lower end. */
    @Test
    void aRangeIsOverTheDimensionOfItsEnds() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            Member first = probe.member("[Time].[Time].[2024].[Q1]");
            Member last = probe.member("[Time].[Time].[2024].[Q3]");

            assertThat(namesOf(control.createMemberRegion(true, first, true, last, false)))
                    .containsExactly("Time");
            assertThat(namesOf(control.createMemberRegion(true, first, true, null, false)))
                    .containsExactly("Time");
        }
    }

    /** Two regions over one dimension cannot be crossed, and the refusal names that dimension. */
    @Test
    void twoRegionsOverOneDimensionCannotBeCrossed() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            CellRegion one = control.createMemberRegion(probe.member("[Geo].[Geo].[A]"), true);
            CellRegion other = control.createMemberRegion(probe.member("[Geo].[Geo].[B]"), true);

            assertThatThrownBy(() -> control.createCrossjoinRegion(one, other))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Geo");
        }
    }

    /** Two regions over different dimensions cannot be united, and the refusal names both sides. */
    @Test
    void twoRegionsOverDifferentDimensionsCannotBeUnited() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            CellRegion geo = control.createMemberRegion(probe.member("[Geo].[Geo].[A]"), true);
            CellRegion time = control.createMemberRegion(probe.member("[Time].[Time].[2024]"), true);

            assertThatThrownBy(() -> control.createUnionRegion(geo, time))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Geo").hasMessageContaining("Time");
        }
    }

    /** A region united with itself is that region, and crossing two dimensions is allowed. */
    @Test
    void whatIsAllowedStaysAllowed() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            CellRegion geo = control.createMemberRegion(probe.member("[Geo].[Geo].[A]"), true);
            CellRegion time = control.createMemberRegion(probe.member("[Time].[Time].[2024]"), true);

            assertThat(namesOf(control.createUnionRegion(geo, geo))).containsExactly("Geo");
            assertThat(namesOf(control.createCrossjoinRegion(geo, time))).hasSize(2);
        }
    }

    /** A region naming no measure names no cell, so forgetting it is refused and says why. */
    @Test
    void aRegionNamingNoMeasureCannotBeForgotten() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            CellRegion geo = control.createMemberRegion(probe.member("[Geo].[Geo].[A]"), true);

            assertThatThrownBy(() -> control.flush(geo)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("measures");
        }
    }

    /** The same region crossed with the measures of its cube names cells, and may be forgotten. */
    @Test
    void crossedWithTheMeasuresItMayBeForgotten() {
        try (ProviderProbe probe = probe()) {
            CacheControl control = probe.cacheControl();
            CellRegion geo = control.createMemberRegion(probe.member("[Geo].[Geo].[A]"), true);
            CellRegion measures = control.createMeasuresRegion(probe.cube("Sales"));

            control.flush(control.createCrossjoinRegion(geo, measures));
        }
    }
}
