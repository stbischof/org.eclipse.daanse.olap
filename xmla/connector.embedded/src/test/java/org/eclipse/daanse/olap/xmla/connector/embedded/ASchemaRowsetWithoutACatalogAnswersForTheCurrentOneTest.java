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
package org.eclipse.daanse.olap.xmla.connector.embedded;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.Rowset;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.XmlaWorld;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A schema rowset asked without CATALOG_NAME and without the {@code Catalog} property answers for the current catalog,
 * as Analysis Services answers for the current database. DAX Studio asks MDSCHEMA_CUBES so and keys the cubes by their
 * names; two catalogs with a cube of one name each are the case that breaks it.
 *
 * <pre>
 *  Lighthouses   cube Visits   (the first catalog, the current one)
 *  Mills         cube Visits
 * </pre>
 */
class ASchemaRowsetWithoutACatalogAnswersForTheCurrentOneTest {

    private static World lighthouses;
    private static World mills;
    private static XmlaWorld both;

    private static World site(String catalog, String place, int visitors) {
        return World.of(Olap.catalog(catalog)
                .cube("Visits", c -> c.dimension("Site", d -> d.hierarchy(h -> h.level("Site"))).measure("Visitors"))
                .build(), store -> store.fact("Visits").at("Site", place).value("Visitors", visitors).add());
    }

    @BeforeAll
    static void start() {
        lighthouses = site("Lighthouses", "Arkona", 300);
        mills = site("Mills", "Gross Raden", 80);
        both = XmlaWorld.of(lighthouses, mills);
    }

    @AfterAll
    static void stop() {
        lighthouses.close();
        mills.close();
    }

    private static String current() {
        Rowset catalog = both.discover("DISCOVER_PROPERTIES", Map.of("PropertyName", "Catalog"));
        return String.valueOf(catalog.row(0).get("Value"));
    }

    @Test
    void theCubesAreTheCubesOfTheCurrentCatalog() {
        Rowset cubes = both.discover("MDSCHEMA_CUBES", Map.of("CUBE_SOURCE", "1"));
        assertThat(cubes.column("CATALOG_NAME")).as("one catalog, the current one\n%s", cubes)
                .containsExactly(current());
    }

    @Test
    void theMeasuresAreTheMeasuresOfTheCurrentCatalog() {
        Rowset measures = both.discover("MDSCHEMA_MEASURES", Map.of());
        assertThat(measures.column("CATALOG_NAME")).as("the current catalog only\n%s", measures).isNotEmpty()
                .allMatch(current()::equals);
    }

    @Test
    void aNamedCatalogIsStillAnswered() {
        assertThat(both.discover("MDSCHEMA_CUBES", Map.of(), "Mills").column("CATALOG_NAME")).as("the named one")
                .containsExactly("Mills");
    }

    @Test
    void theListOfCatalogsKeepsEveryCatalog() {
        assertThat(both.discover("DBSCHEMA_CATALOGS", Map.of()).column("CATALOG_NAME")).as("all catalogs")
                .containsExactlyInAnyOrder("Lighthouses", "Mills");
    }
}
