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
package org.eclipse.daanse.olap.itests.provider.meta;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A default member named without its hierarchy ({@code [USA]}) is looked up in the hierarchy first, then in
 * the whole cube: two hierarchies that both hold a USA each stand at their own, not one at the other's.
 */
class AnUnqualifiedDefaultMemberTest {

    @Test
    void theHierarchyFindsTheMemberAmongItsOwnFirst() {
        try (World world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Stores").level("Country")))
                        .dimension("Warehouse", d -> d.hierarchy(h -> h.noAllMember().defaultMember("[USA]")
                                .level("Country")))
                        .measure("Amount"))
                .build(), store -> store
                        .fact("Sales").at("Store", "USA").at("Warehouse", "Mexico").value("Amount", 1).add()
                        .fact("Sales").at("Store", "Mexico").at("Warehouse", "USA").value("Amount", 2).add())) {
            var warehouse = world.cube("Sales").getHierarchies().stream()
                    .filter(h -> h.getName().equals("Warehouse")).findFirst().orElseThrow();
            assertThat(warehouse.getDefaultMember().getUniqueName()).isEqualTo("[Warehouse].[Warehouse].[USA]");
        }
    }
}
