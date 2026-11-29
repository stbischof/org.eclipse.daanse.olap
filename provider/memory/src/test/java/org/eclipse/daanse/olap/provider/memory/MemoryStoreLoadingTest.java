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

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.junit.jupiter.api.Test;

class MemoryStoreLoadingTest {

    private record Sale(String country, String city, LocalDate day, double amount) {
    }

    private static final CatalogDef CATALOG = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .dimension("Time", d -> d.time().hierarchy(h -> h.level("Year").level("Month").level("Day")))
                    .measure("Amount"))
            .build();

    private static final HierarchyRef STORE = new HierarchyRef("Sales", "Store", "Store");
    private static final HierarchyRef TIME = new HierarchyRef("Sales", "Time", "Time");

    private static Map<Object, Object> byKey(MemoryStore store, LevelRef level) {
        Map<Object, Object> cells = new LinkedHashMap<>();
        store.fetch(new CellQuery(new CubeRef("Sales"), List.of(new MeasureRef("Sales", "Amount")), List.of(level),
                new CellFilter.All()), QueryContext.UNBOUNDED, (c, m, v) -> cells.put(c.get(0).key(), v));
        return cells;
    }

    @Test
    void factsComeFromObjectsAndBringTheirMembers() {
        MemoryStore store = MemoryStore.of(CATALOG).declareMembersFromFacts();
        TimeLevel[] levels = { TimeLevel.YEAR, TimeLevel.MONTH, TimeLevel.DAY };
        store.load("Sales", List.of(new Sale("DE", "Berlin", LocalDate.of(2024, 1, 17), 10),
                new Sale("DE", "Jena", LocalDate.of(2024, 2, 1), 20),
                new Sale("FR", "Paris", LocalDate.of(2025, 1, 2), 40)).stream(),
                (sale, fact) -> fact.at("Store", sale.country(), sale.city())
                        .at("Time", TimeLevel.keyPath(sale.day(), levels)).value("Amount", sale.amount()));

        assertThat(store.roots(STORE, ContextHint.NONE, QueryContext.UNBOUNDED)).extracting(MemberSpec::key)
                .containsExactly("DE", "FR");
        assertThat(byKey(store, TIME.level("Year"))).containsExactly(Map.entry(2024, 30.0), Map.entry(2025, 40.0));
        assertThat(byKey(store, TIME.level("Month"))).containsKeys("Jan", "Feb");
    }

    @Test
    void everyDayOfAPeriodBecomesAMember() {
        MemoryStore store = MemoryStore.of(CATALOG);
        store.members("Time").addDates(LocalDate.of(2023, 12, 30), LocalDate.of(2024, 1, 2), TimeLevel.YEAR,
                TimeLevel.MONTH, TimeLevel.DAY);
        assertThat(store.roots(TIME, ContextHint.NONE, QueryContext.UNBOUNDED)).extracting(MemberSpec::key)
                .containsExactly(2023, 2024);
        assertThat(store.children(List.of(TIME.level("Month").member(2024, "Jan")), ContextHint.NONE,
                QueryContext.UNBOUNDED).values().iterator().next()).extracting(MemberSpec::key).containsExactly(1, 2);
    }

    @Test
    void factsComeFromACsvFile() {
        MemoryStore store = MemoryStore.of(CATALOG).declareMembersFromFacts();
        store.loadCsv("Sales", getClass().getResource("sales.csv"),
                csv -> csv.dimension("Store", "COUNTRY", "CITY").measure("Amount", "AMOUNT"));
        // a quoted field keeps its comma, a line without an amount is a fact without a value
        assertThat(byKey(store, STORE.level("City"))).containsExactly(Map.entry("Berlin", 10.0),
                Map.entry("Jena, Thuringia", 20.0));
        assertThat(store.roots(STORE, ContextHint.NONE, QueryContext.UNBOUNDED)).extracting(MemberSpec::key)
                .containsExactly("DE", "FR");
    }
}
