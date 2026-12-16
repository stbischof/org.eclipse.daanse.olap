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
package org.eclipse.daanse.olap.provider.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MemoryStoreTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop")
            .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
            .cube("Sales", c -> c
                    .dimension("Store", "Geo")
                    .dimension("Customer", "Geo")
                    .dimension("Channel", d -> d.hierarchy(h -> h.level("Channel")))
                    .measure("Amount")
                    .measure("Orders", m -> m.aggregator(AggregatorDef.Standard.COUNT))
                    .measure("Highest", m -> m.aggregator(AggregatorDef.Standard.MAX))
                    .measure("Mean", m -> m.aggregator(AggregatorDef.Standard.AVG)))
            .build();

    private static final HierarchyRef STORE = new HierarchyRef("Sales", "Store", "Geo");
    private static final HierarchyRef CUSTOMER = new HierarchyRef("Sales", "Customer", "Geo");
    private static final HierarchyRef CHANNEL = new HierarchyRef("Sales", "Channel", "Channel");
    private static final MeasureRef AMOUNT = new MeasureRef("Sales", "Amount");

    private MemoryStore store;

    @BeforeEach
    void fill() {
        store = MemoryStore.of(CATALOG);
        store.members("Geo").add("DE", "Berlin").add("DE", "Jena").add("FR", "Paris").add("IT");
        store.members("Channel").add("Web").add("Shop");
        fact("Berlin", "DE", "Paris", "FR", 10);
        fact("Berlin", "DE", "Berlin", "DE", 20);
        fact("Jena", "DE", "Paris", "FR", 30);
        fact("Paris", "FR", "Paris", "FR", 40);
    }

    /** A sale of a store to a customer; the channel is never named. */
    private void fact(String storeCity, String storeCountry, String customerCity, String customerCountry,
            double amount) {
        store.fact("Sales").at("Store", storeCountry, storeCity).at("Customer", customerCountry, customerCity)
                .value("Amount", amount).value("Orders", 1).value("Highest", amount).value("Mean", amount).add();
    }

    private Map<List<Object>, Object> fetch(List<MeasureRef> measures, List<LevelRef> groupBy, CellFilter filter) {
        Map<List<Object>, Object> cells = new LinkedHashMap<>();
        store.fetch(new CellQuery(new CubeRef("Sales"), measures, groupBy, filter), QueryContext.UNBOUNDED,
                (coordinate, measure, value) -> {
                    List<Object> key = new ArrayList<>();
                    coordinate.forEach(m -> key.add(m.key()));
                    key.add(measure.measure());
                    cells.put(key, value);
                });
        return cells;
    }

    @Test
    void everyUsageOfASharedDimensionSeesTheSameMembers() {
        assertThat(store.roots(STORE, ContextHint.NONE, QueryContext.UNBOUNDED))
                .isEqualTo(store.roots(CUSTOMER, ContextHint.NONE, QueryContext.UNBOUNDED))
                .extracting(MemberSpec::key).containsExactly("DE", "FR", "IT");
        MemberRef germany = STORE.level("Country").member("DE");
        MemberRef italy = STORE.level("Country").member("IT");
        Map<MemberRef, List<MemberSpec>> children = store.children(List.of(germany, italy), ContextHint.NONE,
                QueryContext.UNBOUNDED);
        assertThat(children.get(germany)).extracting(MemberSpec::key).containsExactly("Berlin", "Jena");
        assertThat(children.get(germany)).allMatch(MemberSpec::leaf);
        assertThat(children.get(italy)).isEmpty();
    }

    @Test
    void aMemberMayHaveANameOtherThanItsKey() {
        store.members("Channel").addPath(MemberSpec.of(7, "Phone").caption("By phone"));
        assertThat(store.roots(CHANNEL, ContextHint.NONE, QueryContext.UNBOUNDED))
                .extracting(MemberSpec::effectiveName).containsExactly("Web", "Shop", "Phone");
    }

    @Test
    void theUsagesSelectDifferentFacts() {
        assertThat(fetch(List.of(AMOUNT), List.of(STORE.level("Country")), new CellFilter.All()))
                .containsExactly(Map.entry(List.of("DE", "Amount"), 60.0), Map.entry(List.of("FR", "Amount"), 40.0));
        assertThat(fetch(List.of(AMOUNT), List.of(CUSTOMER.level("Country")), new CellFilter.All()))
                .containsExactly(Map.entry(List.of("FR", "Amount"), 80.0), Map.entry(List.of("DE", "Amount"), 20.0));
    }

    @Test
    void aMemberOfAnUpperLevelStandsForTheFactsBelowIt() {
        CellFilter germanStores = new CellFilter.In(STORE, List.of(STORE.level("Country").member("DE")));
        assertThat(fetch(List.of(AMOUNT), List.of(), germanStores)).containsExactly(
                Map.entry(List.of("Amount"), 60.0));
        assertThat(fetch(List.of(AMOUNT), List.of(STORE.level("City")), germanStores)).containsExactly(
                Map.entry(List.of("Berlin", "Amount"), 30.0), Map.entry(List.of("Jena", "Amount"), 30.0));
    }

    @Test
    void exclusionsAndTuples() {
        CellFilter notBerlin = new CellFilter.NotIn(STORE, List.of(STORE.level("City").member("DE", "Berlin")));
        assertThat(fetch(List.of(AMOUNT), List.of(), notBerlin)).containsValue(70.0);

        // (Berlin store, Paris customer) or (Paris store, Paris customer): not the product of the members
        CellFilter tuples = new CellFilter.AnyTuple(List.of(
                List.of(STORE.level("City").member("DE", "Berlin"), CUSTOMER.level("City").member("FR", "Paris")),
                List.of(STORE.level("City").member("FR", "Paris"), CUSTOMER.level("City").member("FR", "Paris"))));
        assertThat(fetch(List.of(AMOUNT), List.of(), tuples)).containsValue(50.0);
    }

    @Test
    void everyMeasureAggregatesItsOwnWay() {
        List<MeasureRef> all = List.of(AMOUNT, new MeasureRef("Sales", "Orders"), new MeasureRef("Sales", "Highest"),
                new MeasureRef("Sales", "Mean"));
        assertThat(fetch(all, List.of(), new CellFilter.All())).containsExactly(
                Map.entry(List.of("Amount"), 100.0), Map.entry(List.of("Orders"), 4.0),
                Map.entry(List.of("Highest"), 40.0), Map.entry(List.of("Mean"), 25.0));
    }

    @Test
    void minimumAndMaximumKeepTheTypeOfTheValues() {
        store.fact("Sales").at("Store", "IT").value("Highest", 7).add();
        CellFilter italy = new CellFilter.In(STORE, List.of(STORE.level("Country").member("IT")));
        assertThat(fetch(List.of(new MeasureRef("Sales", "Highest")), List.of(), italy))
                .containsExactly(Map.entry(List.of("Highest"), 7));
    }

    /**
     * Values of two number types, an int, a long and an exact decimal, compare by their value for the largest and the
     * smallest.
     */
    @Test
    void minimumAndMaximumCompareNumbersOfTwoTypesByTheirValue() {
        store.fact("Sales").at("Store", "IT").value("Highest", 650_000).add();
        store.fact("Sales").at("Store", "IT").value("Highest", 3_000_000_000L).add();
        store.fact("Sales").at("Store", "IT").value("Highest", new BigDecimal("95000000.5")).add();
        CellFilter italy = new CellFilter.In(STORE, List.of(STORE.level("Country").member("IT")));
        assertThat(fetch(List.of(new MeasureRef("Sales", "Highest")), List.of(), italy))
                .as("the long is the largest, though the int came first")
                .containsExactly(Map.entry(List.of("Highest"), 3_000_000_000L));
    }

    @Test
    void aFactCountsForEveryMemberOfADimensionItDoesNotName() {
        LevelRef channel = CHANNEL.level("Channel");
        CellFilter asked = new CellFilter.In(CHANNEL, List.of(channel.member("Web"), channel.member("Shop")));
        // no fact names a channel, so each channel asked for sees all of them
        assertThat(fetch(List.of(AMOUNT), List.of(channel), asked)).containsExactly(
                Map.entry(List.of("Web", "Amount"), 100.0), Map.entry(List.of("Shop", "Amount"), 100.0));
    }

    @Test
    void aFactWithAnEmptyPathBelongsToNoMember() {
        store.fact("Sales").at("Store").at("Customer", "FR", "Paris").value("Amount", 1000).add();
        // the total sees it, no store does
        assertThat(fetch(List.of(AMOUNT), List.of(), new CellFilter.All())).containsValue(1100.0);
        assertThat(fetch(List.of(AMOUNT), List.of(STORE.level("Country")), new CellFilter.All()))
                .containsExactly(Map.entry(List.of("DE", "Amount"), 60.0), Map.entry(List.of("FR", "Amount"), 40.0));
        CellFilter germanStores = new CellFilter.In(STORE, List.of(STORE.level("Country").member("DE")));
        assertThat(fetch(List.of(AMOUNT), List.of(), germanStores)).containsValue(60.0);
    }

    @Test
    void takingAWriteBackKeepsTheFactThatWasLoaded() {
        // a sale of five, and nothing else said about it; writing ten there produces a difference of five,
        // which says exactly what the fact that was loaded says -- same coordinates, same value
        store.fact("Sales").at("Store", "IT").at("Customer", "FR", "Paris").value("Amount", 5.0).add();
        List<MemberRef> italyToParis = List.of(STORE.level("Country").member("IT"),
                CUSTOMER.level("City").member("FR", "Paris"));
        store.write(italyToParis, AMOUNT, 10d, QueryContext.UNBOUNDED);
        assertThat(fetch(List.of(AMOUNT), List.of(), new CellFilter.All())).containsValue(110.0);

        store.rollback();

        assertThat(fetch(List.of(AMOUNT), List.of(), new CellFilter.All())).containsValue(105.0);
    }

    @Test
    void aFactMayNameAMemberInEachHierarchyOfADimension() {
        assertThatThrownBy(() -> store.fact("Sales").at("Nowhere", "x")).isInstanceOf(IllegalArgumentException.class);
        store.fact("Sales").atHierarchy("Store", "Geo", "IT").value("Amount", 5).add();
        CellFilter italy = new CellFilter.In(STORE, List.of(STORE.level("Country").member("IT")));
        assertThat(fetch(List.of(AMOUNT), List.of(), italy)).containsValue(5.0);
    }

    @Test
    void namesThatTheCatalogDoesNotKnowAreRefused() {
        assertThatThrownBy(() -> store.members("Nowhere")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Nowhere");
        assertThatThrownBy(() -> store.fact("Nowhere")).isInstanceOf(IllegalArgumentException.class);
    }
}
