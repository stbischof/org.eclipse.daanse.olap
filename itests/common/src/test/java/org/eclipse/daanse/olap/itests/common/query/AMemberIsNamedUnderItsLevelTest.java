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
package org.eclipse.daanse.olap.itests.common.query;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.testkit.result.ResultAssert;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/** A member is named under its level, {@code [Geo].[City].[Salem]}, whether the level's names are unique or not. */
class AMemberIsNamedUnderItsLevelTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .description("A shop in two states, each with a city called Springfield.")
            .cube("Sales", c -> c.description("What the shop sold, by state and city.")
                    .dimension("Geo", d -> d.description("Where a sale was made; a city name may stand in two states.")
                            .hierarchy(h -> h.allMember("All Geo").level("State").level("City",
                                    l -> l.description("A city; a name two cities share names the first of them."))))
                    .measure("Amount", m -> m.description("The amount sold.")))
            .build(), store -> store
                    .fact("Sales").at("Geo", "East", "Springfield").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "West", "Springfield").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "West", "Salem").value("Amount", 5).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    private static String amountOf(String member) {
        return "WITH MEMBER [Measures].[Name] AS '" + member + ".UniqueName'"
                + " SELECT {[Measures].[Amount], [Measures].[Name]} ON 0 FROM [Sales] WHERE " + member;
    }

    @Test
    void aCityUnderItsLevel() {
        ResultAssert result = assertThatMdx(SHOP.run(amountOf("[Geo].[City].[Salem]")));
        result.cell(on("Measures", "Amount")).hasNumber(5);
        result.cell(on("Measures", "Name")).hasValue("[Geo].[Geo].[West].[Salem]");
    }

    @Test
    void aStateUnderItsHierarchyAndLevel() {
        assertThatMdx(SHOP.run(amountOf("[Geo].[Geo].[State].[West]")))
                .cell(on("Measures", "Amount")).hasNumber(25);
    }

    @Test
    void aSharedNameUnderItsLevelIsTheFirstInLevelOrder() {
        ResultAssert result = assertThatMdx(SHOP.run(amountOf("[Geo].[City].[Springfield]")));
        result.cell(on("Measures", "Amount")).hasNumber(10);
        result.cell(on("Measures", "Name")).hasValue("[Geo].[Geo].[East].[Springfield]");
    }
}
