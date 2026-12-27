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
package org.eclipse.daanse.olap.itests.provider.relational;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.MeasureGroup;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.metadata.relational.DatabaseSchemaDef;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.eclipse.daanse.olap.metadata.relational.TableDef;
import org.eclipse.daanse.olap.metadata.relational.UsageJoin;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * What the relational half of a description tells the runtime about facts: a dimension whose hierarchies read
 * the fact source is the facts; the level a usage joins at is a measure's granularity; two cubes over one
 * fact source deliver the same rows.
 */
class WhatTheRelationalHalfTellsAboutFactsTest {

    private static final DatabaseSchemaDef SHOP = DatabaseSchemaDef.build("shop", s -> s
            .table("sales", t -> t.column("store_id", ValueKind.INTEGER).column("kind", ValueKind.STRING)
                    .column("amount", ValueKind.NUMERIC))
            .table("store", t -> t.column("id", ValueKind.INTEGER).column("country", ValueKind.STRING)
                    .column("city", ValueKind.STRING)));
    private static final TableDef SALES = SHOP.table("sales").orElseThrow();
    private static final TableDef STORE = SHOP.table("store").orElseThrow();

    private static CatalogDef catalog() {
        RelationalSource facts = RelationalSource.Table.of(SALES);
        return Olap.catalog("Shop").schema(SHOP)
                .cube("Sales", c -> c.facts(facts)
                        .dimension("Kind", d -> d.hierarchy(h -> h.rows(facts, SALES.columnNamed("kind")).level("Kind")))
                        .dimension("Store", d -> d.hierarchy(h -> h.rows(RelationalSource.Table.of(STORE),
                                STORE.columnNamed("id")).level("Country").level("City")))
                        .join("Store", new UsageJoin(SALES.columnNamed("store_id"), "Country", null, null))
                        .measure("Amount"))
                .cube("SalesAgain", c -> c.facts(RelationalSource.Table.of(SALES))
                        .dimension("Kind", d -> d.hierarchy(h -> h.level("Kind")))
                        .measure("Amount"))
                .cube("Other", c -> c.facts(RelationalSource.Table.of(STORE))
                        .dimension("Kind", d -> d.hierarchy(h -> h.level("Kind")))
                        .measure("Amount"))
                .build();
    }

    private static Dimension dimension(Cube cube, String name) {
        return cube.getDimensions().stream().filter(d -> d.getName().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aDimensionReadingTheFactSourceIsTheFacts() {
        try (World world = World.of(catalog())) {
            Cube sales = world.cube("Sales");
            assertThat(dimension(sales, "Kind").isFactDimension()).isTrue();
            assertThat(dimension(sales, "Store").isFactDimension()).isFalse();
            assertThat(dimension(sales, "Measures").isFactDimension()).isFalse();
        }
    }

    @Test
    void theLevelAUsageJoinsAtIsTheGranularity() {
        try (World world = World.of(catalog())) {
            Cube sales = world.cube("Sales");
            Measure amount = (Measure) sales.getMeasures().stream().filter(m -> m.getName().equals("Amount"))
                    .findFirst().orElseThrow();
            assertThat(amount.granularityIn(dimension(sales, "Store"))).isPresent().get()
                    .extracting(l -> l.getName()).isEqualTo("Country");
            assertThat(amount.granularityIn(dimension(sales, "Kind"))).isEmpty();
        }
    }

    /** The groups of two cubes over one fact source read the same rows; the groups of a cube over another do not. */
    @Test
    void twoCubesOverOneFactSourceDeliverTheSameRows() {
        try (World world = World.of(catalog())) {
            MeasureGroup sales = world.cube("Sales").getMeasureGroups().getFirst();
            assertThat(sales.standsForTheSameFactsAs(world.cube("SalesAgain").getMeasureGroups().getFirst())).isTrue();
            assertThat(sales.standsForTheSameFactsAs(world.cube("Other").getMeasureGroups().getFirst())).isFalse();
        }
    }
}
