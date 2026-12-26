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
package org.eclipse.daanse.olap.itests.provider.writeback;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.AllocationPolicy;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.junit.jupiter.api.Test;

/**
 * A role writes into a cube only where it may (SSAS CubePermission Write, which is None unless granted): a
 * role that reads the cube is refused, one granted write writes, a union writes where one of its roles may, and a
 * role that holds the whole catalog writes everywhere, as an administrator does.
 */
class ARoleWritesOnlyWhereItMayTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount"))
            .role("Reader", r -> r.cube("Sales", Access.Cube.ALL))
            .role("Writer", r -> r.cube("Sales", Access.Cube.ALL, c -> c.write()))
            .role("Owner", r -> r.catalog(Access.Catalog.ALL))
            .unionRole("ReaderAndWriter", "Reader", "Writer")
            .build();

    private static final String GERMANY = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Store].[DE]";

    private static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Store", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Store", "DE", "Jena").value("Amount", 20).add());
    }

    private static Cell germany(Connection connection) {
        connection.setScenario(connection.createScenario());
        return MdxRun.on(connection).mdx(GERMANY).onlyCell();
    }

    @Test
    void aRoleThatOnlyReadsIsRefused() {
        try (World world = shop()) {
            Cell cell = germany(world.connection("Reader"));
            assertThatThrownBy(() -> cell.setValue(null, 100, AllocationPolicy.EQUAL_ALLOCATION))
                    .hasMessageContaining("may not write").hasMessageContaining("Sales");
        }
    }
}
