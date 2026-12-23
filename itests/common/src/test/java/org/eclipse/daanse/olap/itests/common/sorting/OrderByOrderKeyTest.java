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
package org.eclipse.daanse.olap.itests.common.sorting;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * Order by Member.OrderKey without BREAK sorts hierarchically: an ancestor before its descendants, siblings by
 * their keys; DESC turns the siblings around and nothing else.
 */
class OrderByOrderKeyTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.level("Region").level("City")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "North", "N1").value("Amount", 1).add()
                    .fact("Sales").at("Geo", "North", "N2").value("Amount", 2).add()
                    .fact("Sales").at("Geo", "South", "S1").value("Amount", 3).add()
                    .fact("Sales").at("Geo", "South", "S2").value("Amount", 4).add());

    static final String BY_KEY = "SELECT {[Measures].[Amount]} ON 0, Order([Geo].[Geo].Members,"
            + " [Geo].[Geo].CurrentMember.OrderKey, %s) ON 1 FROM [Sales]";

    @AfterAll
    static void close() {
        SHOP.close();
    }

    @Test
    void ascendingKeepsTheHierarchyAndOrdersTheSiblings() {
        assertThatMdx(SHOP.run(BY_KEY.formatted("ASC"))).rows().hasNames("All Geo", "North", "N1", "N2", "South",
                "S1", "S2");
    }

    @Test
    void descendingTurnsOnlyTheSiblingsAround() {
        assertThatMdx(SHOP.run(BY_KEY.formatted("DESC"))).rows().hasNames("All Geo", "South", "S2", "S1", "North",
                "N2", "N1");
    }
}
