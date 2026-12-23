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
 * The first cube of a catalog is the base, and MDSCHEMA_CUBES tells the others to be perspectives of it. A client that
 * names a cube only when it is a perspective, as DAX Studio does, reaches every cube of the catalog this way.
 *
 * <pre>
 *  Hiddensee  Ferries                 one cube
 *  Ruegen     Harbours, Ferries       two cubes, Harbours the first
 * </pre>
 */
class TheBaseCubeOfACatalogTest {

    private static World hiddensee;
    private static World ruegen;

    @BeforeAll
    static void start() {
        hiddensee = World.of(Olap.catalog("Hiddensee").cube("Ferries", c -> c
                .dimension("Port", d -> d.hierarchy(h -> h.level("Port"))).measure("Passengers")).build(),
                store -> store.fact("Ferries").at("Port", "Vitte").value("Passengers", 120).add());
        ruegen = World.of(Olap.catalog("Ruegen")
                .cube("Harbours", c -> c.dimension("Quay", d -> d.hierarchy(h -> h.level("Quay")))
                        .measure("Berths"))
                .cube("Ferries", c -> c.dimension("Port", d -> d.hierarchy(h -> h.level("Port")))
                        .measure("Passengers"))
                .build(), store -> {
                    store.fact("Harbours").at("Quay", "Sassnitz").value("Berths", 9).add();
                    store.fact("Ferries").at("Port", "Vitte").value("Passengers", 120).add();
                });
    }

    @AfterAll
    static void stop() {
        hiddensee.close();
        ruegen.close();
    }

    @Test
    void theFirstCubeIsTheBaseAndTheOthersArePerspectivesOfIt() {
        Rowset cubes = XmlaWorld.of(ruegen).discover("MDSCHEMA_CUBES", Map.of("CUBE_SOURCE", "1"));

        assertThat(cubes.column("CUBE_NAME")).containsExactly("Harbours", "Ferries");
        assertThat(cubes.column("BASE_CUBE_NAME")).containsExactly(null, "Harbours");
    }

    @Test
    void theBaseStaysTheSameWhereOneCubeIsAskedFor() {
        Rowset cubes = XmlaWorld.of(ruegen).discover("MDSCHEMA_CUBES", Map.of("CUBE_NAME", "Ferries"));

        assertThat(cubes.column("BASE_CUBE_NAME")).containsExactly("Harbours");
    }

    @Test
    void theOnlyCubeOfACatalogIsNoPerspective() {
        Rowset cubes = XmlaWorld.of(hiddensee).discover("MDSCHEMA_CUBES", Map.of());

        assertThat(cubes.column("BASE_CUBE_NAME")).containsOnlyNulls();
    }
}
