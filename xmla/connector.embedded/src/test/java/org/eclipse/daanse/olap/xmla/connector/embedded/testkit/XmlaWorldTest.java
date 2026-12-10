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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.embedded.testkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class XmlaWorldTest {

    private final World shop = shop("Shop");
    private final World depot = shop("Depot");

    /** A catalog with one cube Sales: Store (Country, City) with DE (Berlin 10, Jena 20). */
    private static World shop(String name) {
        return World.of(Olap.catalog(name)
                .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                        .measure("Amount"))
                .build(), store -> store.fact("Sales").at("Store", "DE", "Berlin").value("Amount", 10).add()
                        .fact("Sales").at("Store", "DE", "Jena").value("Amount", 20).add());
    }

    @AfterEach
    void close() {
        shop.close();
        depot.close();
    }

    @Test
    void discoverAnswersTheRowsUnderTheirWireNames() {
        Rowset cubes = XmlaWorld.of(shop).discover("MDSCHEMA_CUBES", Map.of());
        assertThat(cubes.column("CUBE_NAME")).as("the cubes of the catalog\n%s", cubes).containsExactly("Sales");
        assertThat(cubes.row(0).has("CATALOG_NAME")).as("the row carries the catalog's column").isTrue();
        assertThat(cubes.row(0).shows("CATALOG_NAME", "Shop")).as("and names the catalog").isTrue();
    }

    @Test
    void twoWorldsAreTwoCatalogs() {
        XmlaWorld both = XmlaWorld.of(shop, depot);
        assertThat(both.discover("DBSCHEMA_CATALOGS", Map.of()).column("CATALOG_NAME")).as("the catalogs")
                .containsExactlyInAnyOrder("Shop", "Depot");
        assertThat(both.discover("MDSCHEMA_CUBES", Map.of(), "Depot").column("CATALOG_NAME"))
                .as("the cubes of the catalog asked for").containsExactly("Depot");
    }

    @Test
    void aRowsetWithoutANameIsRefusedBeforeTheConnectorIsAsked() {
        assertThatThrownBy(() -> XmlaWorld.of(shop).discover("MDSCHEMA_NOTHING", Map.of()))
                .as("a rowset no client could ask for").isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("MDSCHEMA_NOTHING");
    }

    @Test
    void aNumberIsShownByItsValue() {
        assertThat(XmlaRow.same(10, 10L)).as("an int and a long of the same value").isTrue();
        assertThat(XmlaRow.same("10", 10)).as("a text and the number it reads as").isTrue();
        assertThat(XmlaRow.same(null, 10)).as("nothing and a number").isFalse();
    }
}
