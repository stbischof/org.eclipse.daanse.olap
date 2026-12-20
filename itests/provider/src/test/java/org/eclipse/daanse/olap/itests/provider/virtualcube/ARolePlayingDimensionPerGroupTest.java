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
package org.eclipse.daanse.olap.itests.provider.virtualcube;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.ResultAssert;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A role-playing dimension per measure group, in the art that is handed its facts: one dimension of days used twice
 * by one group and once by another, each fact naming its member in each usage.
 *
 * <pre>
 * Orders  over OrderFacts  (Order Date, Ship Date): Amount   (Mon,Tue,10) (Mon,Wed,20) (Tue,Wed,5)
 * Returns over ReturnFacts (Ship Date):            Qty      (Wed,4) (Tue,1)
 * </pre>
 */
class ARolePlayingDimensionPerGroupTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .dimension("Day", d -> d.hierarchy("Days", h -> h.allMember("All Days").level("Day")))
            .cube("Shop", c -> c.dimension("Order Date", "Day").dimension("Ship Date", "Day")
                    .measure("Orders", "Amount", m -> { })
                    .measure("Returns", "Qty", m -> { })
                    .measureGroup("Orders", g -> g.factSet("OrderFacts").dimension("Order Date").dimension("Ship Date"))
                    .measureGroup("Returns", g -> g.factSet("ReturnFacts").dimension("Ship Date")))
            .build(), store -> store
                    .fact("OrderFacts").at("Order Date", "Mon").at("Ship Date", "Tue").value("Amount", 10).add()
                    .fact("OrderFacts").at("Order Date", "Mon").at("Ship Date", "Wed").value("Amount", 20).add()
                    .fact("OrderFacts").at("Order Date", "Tue").at("Ship Date", "Wed").value("Amount", 5).add()
                    .fact("ReturnFacts").at("Ship Date", "Wed").value("Qty", 4).add()
                    .fact("ReturnFacts").at("Ship Date", "Tue").value("Qty", 1).add()));

    @Test
    void eachUsageSplitsByItsOwnMember(World world) {
        ResultAssert byOrder = assertThatMdx(world.run(
                "SELECT {[Measures].[Amount]} ON 0, [Order Date].[Days].[Day].Members ON 1 FROM [Shop]"));
        byOrder.cell(on("Measures", "Amount"), on("Order Date", "Mon")).hasValue(30);
        byOrder.cell(on("Measures", "Amount"), on("Order Date", "Tue")).hasValue(5);
        ResultAssert byShip = assertThatMdx(world.run(
                "SELECT {[Measures].[Amount], [Measures].[Qty]} ON 0, NON EMPTY [Ship Date].[Days].[Day].Members ON 1"
                        + " FROM [Shop]"));
        byShip.rows().hasNames("Tue", "Wed");
        byShip.cell(on("Measures", "Amount"), on("Ship Date", "Wed")).hasValue(25);
        byShip.cell(on("Measures", "Qty"), on("Ship Date", "Wed")).hasValue(4);
        byShip.cell(on("Measures", "Qty"), on("Ship Date", "Tue")).hasValue(1);
    }

    @Test
    void bothUsagesTogetherSplitTheOrdersByBoth(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                + " NON EMPTY [Order Date].[Days].[Day].Members * [Ship Date].[Days].[Day].Members ON 1 FROM [Shop]"))
                .rows().hasSize(3);
    }
}
