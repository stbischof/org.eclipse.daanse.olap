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
package org.eclipse.daanse.olap.itests.provider.access.rollup;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * A slicer that names exactly the children a role may see counts those children, so the policy of the role
 * never reaches the cell.
 *
 * <pre>
 * Geo              Amount
 * All Geo            35
 * └─ DE              35     granted
 *    ├─ Berlin       10
 *    ├─ Jena         20     locked away
 *    └─ Kiel          5
 * </pre>
 */
class SlicerNamingTheVisibleChildrenTest {

    static final String VISIBLE_CHILDREN = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]"
            + " WHERE {[Geo].[DE].[Berlin], [Geo].[DE].[Kiel]}";

    static void seesGermanyWithoutJena(RoleBuilder role, Access.Rollup rollup) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                .rollup(rollup)
                .member("[Geo].[DE]", Access.Member.ALL)
                .member("[Geo].[DE].[Jena]", Access.Member.NONE)));
    }

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount"))
            .role("Full", r -> seesGermanyWithoutJena(r, Access.Rollup.FULL))
            .role("Partial", r -> seesGermanyWithoutJena(r, Access.Rollup.PARTIAL))
            .role("Hidden", r -> seesGermanyWithoutJena(r, Access.Rollup.HIDDEN))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add()
                .fact("Sales").at("Geo", "DE", "Kiel").value("Amount", 5).add());
    }

    @Nested
    class WhenTheSlicerHoldsEveryChildTheRoleMaySee {

        @Test
         @Disabled("Expected: naming every child the role may see counts those and not the locked one. Today: the query fails, a measure of this provider does not know its cube and the aggregation asks it for the dimensions it does not join.")
       void fullCountsThoseChildrenAndNotTheLockedOne() {
            try (World world = shop()) {
                assertThatMdx(world.run(VISIBLE_CHILDREN, "Full")).cell(on("Measures", "Amount")).hasValue(15);
            }
        }

        @Test
        void partialCountsThoseChildren() {
            try (World world = shop()) {
                assertThatMdx(world.run(VISIBLE_CHILDREN, "Partial")).cell(on("Measures", "Amount")).hasValue(15);
            }
        }

        @Test
         @Disabled("Expected: naming every child the role may see gives their sum. Today: the query fails, a measure of this provider does not know its cube and the aggregation asks it for the dimensions it does not join.")
       void hiddenCountsThoseChildrenInsteadOfEmptyingTheCell() {
            try (World world = shop()) {
                assertThatMdx(world.run(VISIBLE_CHILDREN, "Hidden")).cell(on("Measures", "Amount")).hasValue(15);
            }
        }
    }
}
