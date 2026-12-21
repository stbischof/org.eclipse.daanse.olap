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
package org.eclipse.daanse.olap.itests.function.nonempty;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.CellView;
import org.junit.jupiter.api.Test;

/**
 * A NonEmptyCrossJoin in a cell's formula reads the cell's context: under a year on the rows it counts the
 * pairs of that year, as Analysis Services does, not every pair in every row.
 */
class NonEmptyCrossJoinInACellReadsTheCellsContextTest {

    static World shop() {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                        .dimension("Product", d -> d.hierarchy(h -> h.level("Category")))
                        .dimension("Year", d -> d.hierarchy(h -> h.level("Year"))).measure("Amount"))
                .build(), store -> store
                        .fact("Sales").at("Store", "Berlin").at("Product", "Boats").at("Year", "2023").value("Amount", 1).add()
                        .fact("Sales").at("Store", "Jena").at("Product", "Boats").at("Year", "2023").value("Amount", 1).add()
                        .fact("Sales").at("Store", "Wien").at("Product", "Cars").at("Year", "2024").value("Amount", 1).add()
                        .fact("Sales").at("Store", "Berlin").at("Product", "Cars").at("Year", "2024").value("Amount", 1).add()
                        .fact("Sales").at("Store", "Jena").at("Product", "Cars").at("Year", "2024").value("Amount", 1).add());
    }

    static List<Object> values(World world, String mdx) {
        return world.run(mdx).view().orElseThrow().cells().stream().map(CellView::value).toList();
    }

    static final String PAIRS = "WITH MEMBER [Measures].[Pairs] AS"
            + " Count(NonEmptyCrossJoin([Store].[Store].[City].Members, [Product].[Product].[Category].Members))";

    @Test
    void underAYearOnTheRowsTheCellCountsThePairsOfThatYear() {
        try (World world = shop()) {
            assertThat(values(world, PAIRS + " SELECT {[Measures].[Pairs]} ON 0,"
                    + " {[Year].[Year].[Year].Members, [Year].[Year].DefaultMember} ON 1 FROM [Sales]"))
                    .as("2023, 2024, all years").containsExactly(2, 3, 5);
        }
    }

    @Test
    void aYearInTheSlicerIsTheCellsContextAsWell() {
        try (World world = shop()) {
            assertThat(values(world, PAIRS + " SELECT {[Measures].[Pairs]} ON 0 FROM [Sales] WHERE [Year].[Year].[2023]"))
                    .containsExactly(2);
        }
    }
}
