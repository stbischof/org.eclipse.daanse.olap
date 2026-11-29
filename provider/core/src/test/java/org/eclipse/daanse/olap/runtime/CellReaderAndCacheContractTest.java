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


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.result.NullValue;
import org.eclipse.daanse.olap.api.result.ObjectValue;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.eclipse.daanse.olap.provider.core.testkit.RecordingCellSource;
import org.junit.jupiter.api.Test;

/**
 * The cell reader and the shared cell cache as contracts: what a read books, what an answer of the source
 * may put into the cache, and what the cache keeps.
 *
 * <pre>
 * Sales (Product, Channel)  Sold: Tea/Web 10, Tea/Shop 5, Mug/Web 7
 * Stock (Product)           OnHand: Tea 100
 * </pre>
 */
class CellReaderAndCacheContractTest {

    static CatalogDef shop() {
        return Olap.catalog("Shop")
                .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                .dimension("Channel", d -> d.hierarchy(h -> h.allMember("All Channel").level("Channel")))
                .cube("Sales", c -> c.dimension("Product").dimension("Channel").measure("Sold"))
                .cube("Stock", c -> c.dimension("Product").measure("OnHand"))
                .build();
    }

    static ProviderProbe probe() {
        return ProviderProbe.of(shop()).filledWith(store -> store
                .fact("Sales").at("Product", "Tea").at("Channel", "Web").value("Sold", 10).add()
                .fact("Sales").at("Product", "Tea").at("Channel", "Shop").value("Sold", 5).add()
                .fact("Sales").at("Product", "Mug").at("Channel", "Web").value("Sold", 7).add()
                .fact("Stock").at("Product", "Tea").value("OnHand", 100).add());
    }

    // ---- zellLeser/006 what a read books ------------------------------------------------------------------

    @Test
    void anUnknownCellIsBookedOnceAndCountedOnce() {
        try (ProviderProbe probe = probe()) {
            Member tea = probe.member("Sales", "[Product].[Product].[Tea]");
            Member all = probe.member("Sales", "[Channel].[Channel].[All Channel]");
            CellReading reading = probe.readingWithoutCache("Sales");
            assertThat(reading.ask("Sold", tea, all)).isSameAs(NotLoaded.INSTANCE);
            assertThat(reading.ask("Sold", tea, all)).isSameAs(NotLoaded.INSTANCE);
            assertThat(reading.booked()).isEqualTo(1);
            assertThat(reading.misses()).isEqualTo(1);
            assertThat(reading.load()).isTrue();
            assertThat(reading.valueAt("Sold", tea, all)).isEqualTo(15.0);
            assertThat(reading.load()).as("nothing booked, nothing loaded").isFalse();
        }
    }

    /**
     * The settled view is the reader a named set is evaluated against for the last time, after every load (Mondrian's
     * cache reader, "never lies"): it answers what is known and calls the rest empty, books nothing and leaves the
     * reader as it was, so that the final evaluation cannot start another round of loading.
     */
    @Test
    void theSettledViewAnswersWhatIsKnownAndBooksNothing() {
        try (ProviderProbe probe = probe()) {
            Member tea = probe.member("Sales", "[Product].[Product].[Tea]");
            Member mug = probe.member("Sales", "[Product].[Product].[Mug]");
            Member all = probe.member("Sales", "[Channel].[Channel].[All Channel]");
            CellReading reading = probe.readingWithoutCache("Sales");
            assertThat(reading.askSettled("Sold", tea, all)).isSameAs(NullValue.INSTANCE);
            assertThat(reading.booked()).isZero();
            assertThat(reading.misses()).isZero();
            assertThat(reading.dirty()).isFalse();
            assertThat(reading.valueAt("Sold", tea, all)).isEqualTo(15.0);
            assertThat(reading.askSettled("Sold", tea, all)).isEqualTo(new ObjectValue(15.0));
            assertThat(reading.askSettled("Sold", mug, all)).isSameAs(NullValue.INSTANCE);
            assertThat(reading.booked()).isZero();
            assertThat(reading.dirty()).isFalse();
        }
    }

    @Test
    void aNullMemberInTheCoordinateIsEmptyAtOnceWithoutBooking() {
        try (ProviderProbe probe = probe()) {
            Member tea = probe.member("Sales", "[Product].[Product].[Tea]");
            Member nothing = probe.member("Sales", "[Channel].[Channel].[All Channel]").getHierarchy().getNullMember();
            CellReading reading = probe.readingWithoutCache("Sales");
            assertThat(reading.ask("Sold", tea, nothing)).isSameAs(NullValue.INSTANCE);
            assertThat(reading.booked()).isZero();
            assertThat(reading.misses()).isZero();
            assertThat(reading.load()).isFalse();
        }
    }

    @Test
    void aCellQueryAndItsFiltersKeepCopiesOfTheirLists() {
        HierarchyRef product = new HierarchyRef("Sales", "Product", "Product");
        LevelRef level = product.level("Product");
        List<MeasureRef> measures = new ArrayList<>(List.of(new MeasureRef("Sales", "Sold")));
        List<LevelRef> groupBy = new ArrayList<>(List.of(level));
        List<MemberRef> members = new ArrayList<>(List.of(level.member("Tea")));
        CellFilter.In in = new CellFilter.In(product, members);
        CellQuery query = new CellQuery(new CubeRef("Sales"), measures, groupBy, in);
        measures.clear();
        groupBy.clear();
        members.add(level.member("Mug"));
        assertThat(query.measures()).hasSize(1);
        assertThat(query.groupBy()).containsExactly(level);
        assertThat(in.members()).containsExactly(level.member("Tea"));
        assertThatThrownBy(() -> query.measures().add(new MeasureRef("Sales", "X"))).isInstanceOf(UnsupportedOperationException.class);
        List<MeasureRef> withNull = new ArrayList<>();
        withNull.add(null);
        assertThatThrownBy(() -> new CellQuery(new CubeRef("Sales"), withNull, List.of(), new CellFilter.All()))
                .isInstanceOf(NullPointerException.class);
        List<MemberRef> nullMember = new ArrayList<>();
        nullMember.add(null);
        assertThatThrownBy(() -> new CellFilter.NotIn(product, nullMember)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void aCellQueryGroupingTwoLevelsOfOneHierarchyIsRefused() {
        HierarchyRef store = new HierarchyRef("Sales", "Store", "Store");
        assertThatThrownBy(() -> new CellQuery(new CubeRef("Sales"), List.of(new MeasureRef("Sales", "Sold")),
                List.of(store.level("Country"), store.level("City")), new CellFilter.All()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("[Store].[Store]");
    }

    // ---- zellLeser/003 what an answer may put into the cache -----------------------------------------------

    @Test
    void onlyAskedCellsOfAnAnswerAreTakenAndAnUnansweredOneIsEmpty() {
        RecordingCellSource source = RecordingCellSource.answeringNothing().alsoDelivering((query, sink) -> {
            if (query.groupBy().isEmpty()) {
                return;
            }
            LevelRef product = query.groupBy().get(0);
            MeasureRef sold = query.measures().get(0);
            HierarchyRef channel = new HierarchyRef("Sales", "Channel", "Channel");
            sink.cell(List.of(product.member("Tea"), channel.level("Channel").member("Web")), sold, 1.0); // longer
            sink.cell(List.of(product.member("Tea")), new MeasureRef("Sales", "Nope"), 2.0);            // unknown measure
            sink.cell(List.of(product.member("Tea")), sold, null);                                        // a null value
            sink.cell(List.of(product.member("Mug")), sold, 5.0);                                         // not asked
        });
        try (ProviderProbe probe = probe().cellsFrom(source)) {   // the members from the facts, the cells from the source alone
            Member tea = probe.member("Sales", "[Product].[Product].[Tea]");
            Member mug = probe.member("Sales", "[Product].[Product].[Mug]");
            Member all = probe.member("Sales", "[Channel].[Channel].[All Channel]");
            CellReading reading = probe.reading("Sales");
            assertThat(reading.valueAt("Sold", tea, all)).as("asked, not delivered: empty").isNull();
            assertThat(probe.cellCache().size()).as("only the asked cell, as known empty").isEqualTo(1);
            CellReading next = probe.reading("Sales");
            assertThat(next.ask("Sold", mug, all)).as("the unasked member was not taken").isSameAs(NotLoaded.INSTANCE);
            assertThat(next.ask("Sold", tea, all)).as("the known empty cell is not asked again").isSameAs(NullValue.INSTANCE);
        }
    }

    // ---- zellCache/009 a cancelled load caches nothing ------------------------------------------------------

    @Test
    void aCancelledLoadLeavesNothingInTheSharedCacheAndTheNextReadAsksAgain() {
        QueryContext cancelled = new QueryContext() {
            @Override
            public boolean isCancelled() {
                return true;
            }

            @Override
            public Optional<Instant> deadline() {
                return Optional.empty();
            }
        };
        try (ProviderProbe probe = probe()) {
            Member tea = probe.member("Sales", "[Product].[Product].[Tea]");
            Member mug = probe.member("Sales", "[Product].[Product].[Mug]");
            Member all = probe.member("Sales", "[Channel].[Channel].[All Channel]");
            CellReading broken = probe.reading("Sales", cancelled);
            broken.ask("Sold", tea, all);
            broken.ask("Sold", mug, all);
            broken.load();
            assertThat(probe.cellCache().size()).as("nothing of a cancelled load is kept").isZero();
            int before = probe.cells().fetches().size();
            CellReading next = probe.reading("Sales");
            assertThat(next.valueAt("Sold", tea, all)).isEqualTo(15.0);
            assertThat(next.valueAt("Sold", mug, all)).isEqualTo(7.0);
            assertThat(probe.cells().fetches().size()).as("the source is asked again").isGreaterThan(before);
        }
    }

    // ---- zellCache/007 the cache itself ------------------------------------------------------------------

    @Test
    void theCacheKeepsEmptyApartFromUnknownCountsAndCopiesTheCoordinate() {
        try (ProviderProbe probe = probe()) {
            RuntimeCube sales = probe.cube("Sales");
            RuntimeMeasure sold = (RuntimeMeasure) sales.getMeasures().get(0);
            RuntimeMember tea = (RuntimeMember) probe.member("Sales", "[Product].[Product].[Tea]");
            RuntimeMember mug = (RuntimeMember) probe.member("Sales", "[Product].[Product].[Mug]");
            RuntimeMember all = (RuntimeMember) probe.member("Sales", "[Channel].[Channel].[All Channel]");
            RuntimeCellCache cache = new RuntimeCellCache(0);
            List<RuntimeMember> coordinate = new ArrayList<>(List.of(tea, all));
            assertThat(cache.get(sales, sold, coordinate)).as("unknown").isNull();
            cache.put(sales, sold, coordinate, RuntimeCellCache.EMPTY, cache.generation());
            coordinate.set(0, mug);
            assertThat(cache.get(sales, sold, List.of(tea, all))).as("known empty, under the copied key").isSameAs(RuntimeCellCache.EMPTY);
            assertThat(cache.get(sales, sold, List.of(mug, all))).isNull();
            assertThat(cache.hits()).isEqualTo(1);
            assertThat(cache.misses()).isEqualTo(2);
            long stale = cache.generation();
            cache.clear();
            cache.put(sales, sold, List.of(mug, all), 7.0, stale);
            assertThat(cache.size()).as("a value read before a forgetting is not kept").isZero();
        }
    }

    @Test
    void theCacheEvictsAtItsSizeAndForgetsByCube() {
        try (ProviderProbe probe = probe()) {
            RuntimeCube sales = probe.cube("Sales");
            RuntimeCube stock = probe.cube("Stock");
            RuntimeMeasure sold = (RuntimeMeasure) sales.getMeasures().get(0);
            RuntimeMeasure onHand = (RuntimeMeasure) stock.getMeasures().get(0);
            RuntimeMember tea = (RuntimeMember) probe.member("Sales", "[Product].[Product].[Tea]");
            RuntimeMember mug = (RuntimeMember) probe.member("Sales", "[Product].[Product].[Mug]");
            RuntimeMember all = (RuntimeMember) probe.member("Sales", "[Channel].[Channel].[All Channel]");

            RuntimeCellCache small = new RuntimeCellCache(2);
            small.put(sales, sold, List.of(tea, all), 15.0, small.generation());
            small.put(sales, sold, List.of(mug, all), 7.0, small.generation());
            small.put(stock, onHand, List.of(tea), 100.0, small.generation());
            assertThat(small.size()).as("at most its size").isLessThanOrEqualTo(2);

            RuntimeCellCache unbounded = new RuntimeCellCache(-1);
            unbounded.put(sales, sold, List.of(tea, all), 15.0, unbounded.generation());
            unbounded.put(sales, sold, List.of(mug, all), 7.0, unbounded.generation());
            unbounded.put(stock, onHand, List.of(tea), 100.0, unbounded.generation());
            assertThat(unbounded.size()).as("0 or negative means a million").isEqualTo(3);
            unbounded.invalidate(sales);
            assertThat(unbounded.size()).isEqualTo(1);
            assertThat(unbounded.get(stock, onHand, List.of(tea))).isEqualTo(100.0);
            unbounded.clear();
            assertThat(unbounded.size()).isZero();
        }
    }
}
