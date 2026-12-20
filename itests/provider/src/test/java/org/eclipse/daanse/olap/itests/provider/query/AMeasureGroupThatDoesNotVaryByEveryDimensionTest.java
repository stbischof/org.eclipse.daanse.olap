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
package org.eclipse.daanse.olap.itests.provider.query;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.function.Consumer;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.MeasureGroupBuilder;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A measure group says which dimensions its measures vary by. Where a dimension it does not vary by stands
 * at one of its members, the group reads the whole of that dimension (the default, as SSAS) -- or, when it
 * says false, the measure is empty there. The picture shows false.
 *
 * <pre>
 *                  Amount (group "Sales")   Shipped (group "Warehouse")
 *  Customer All              30                        12
 *  ├─ F                      10                     (empty)
 *  └─ M                      20                     (empty)
 *
 *  group "Sales"     varies by Store and Customer
 *  group "Warehouse" varies by Store only
 * </pre>
 */
class AMeasureGroupThatDoesNotVaryByEveryDimensionTest {

    private static final String BOTH_BY_GENDER = "SELECT {[Measures].[Amount], [Measures].[Shipped]} ON 0,"
            + " [Customer].[Gender].Members ON 1 FROM [Trade]";
    private static final String BOTH_WHOLE = "SELECT {[Measures].[Amount], [Measures].[Shipped]} ON 0 FROM [Trade]";

    private static CatalogDef trade(Consumer<MeasureGroupBuilder> warehouse) {
        return Olap.catalog("Trade")
                .dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                .dimension("Customer", d -> d.hierarchy(h -> h.level("Gender")))
                .cube("Trade", c -> c
                        .dimension("Store").dimension("Customer")
                        .measureGroup("Sales", g -> g.dimension("Store").dimension("Customer"))
                        .measureGroup("Warehouse", g -> {
                            g.dimension("Store");
                            warehouse.accept(g);
                        })
                        .measure("Sales", "Amount", m -> { })
                        .measure("Warehouse", "Shipped", m -> { }))
                .build();
    }

    private static World world(Consumer<MeasureGroupBuilder> warehouse) {
        return World.of(trade(warehouse), store -> store
                .fact("Trade").at("Store", "Berlin").at("Customer", "F").value("Amount", 10).add()
                .fact("Trade").at("Store", "Jena").at("Customer", "M").value("Amount", 20).add()
                .fact("Trade").at("Store", "Berlin").value("Shipped", 5).add()
                .fact("Trade").at("Store", "Jena").value("Shipped", 7).add());
    }

    @Test
    void aMeasureIsEmptyWhereADimensionItDoesNotVaryByStandsAtOneOfItsMembers() {
        try (World world = world(g -> g.ignoreUnrelatedDimensions(false))) {
            assertThatMdx(world.run(BOTH_BY_GENDER)).rows().hasNames("F", "M");
            assertThatMdx(world.run(BOTH_BY_GENDER)).values(10.0, null, 20.0, null);
        }
    }

    @Test
    void theWholeOfThatDimensionShowsTheWholeValue() {
        try (World world = world(g -> g.ignoreUnrelatedDimensions(false))) {
            assertThatMdx(world.run(BOTH_WHOLE)).values(30.0, 12.0);
        }
    }

    @Test
    void aGroupReadsTheWholeInEveryRowUnlessToldOtherwise() {
        try (World world = world(g -> { })) {
            assertThatMdx(world.run(BOTH_BY_GENDER)).values(10.0, 12.0, 20.0, 12.0);
        }
    }

    @Test
    void aCubeWhoseGroupNamesNoDimensionVariesByAllOfThem() {
        CatalogDef plain = Olap.catalog("Shop")
                .dimension("Customer", d -> d.hierarchy(h -> h.level("Gender")))
                .cube("Shop", c -> c.dimension("Customer").measure("Amount"))
                .build();
        try (World world = World.of(plain, store -> store
                .fact("Shop").at("Customer", "F").value("Amount", 10).add()
                .fact("Shop").at("Customer", "M").value("Amount", 20).add())) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                    + " [Customer].[Gender].Members ON 1 FROM [Shop]")).values(10.0, 20.0);
        }
    }
}
