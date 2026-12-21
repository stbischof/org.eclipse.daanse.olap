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
package org.eclipse.daanse.olap.itests.common.axes;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * In which order the slicer and the axes are evaluated, and what an axis that refers to another sees.
 *
 * <pre>
 * Geo (All Geo) > Country DE, FR, IT;  Year (All Year) > 2023, 2024
 *   DE/2023 10, DE/2024 30, FR/2023 25, IT/2024 5
 * </pre>
 */
class HowAxesAreEvaluatedTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "DE").at("Year", "2024").value("Amount", 30).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2023").value("Amount", 25).add()
                        .fact("Sales").at("Geo", "IT").at("Year", "2024").value("Amount", 5).add());
    }

    private static List<String> rows(World world, String mdx) {
        var outcome = world.run(mdx);
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.failure().orElse(null))).axis(1).orElseThrow().uniqueNames();
    }

    @Test
    void theSlicerComesFirstAndWithoutItTheFilterReadsTheAllMember() {
        try (World world = world()) {
            assertThat(rows(world, "SELECT {[Measures].[Amount]} ON 0, Filter([Geo].[Geo].[Country].Members, "
                    + "[Measures].[Amount] > 20) ON 1 FROM [Sales] WHERE [Year].[Year].[2023]")).containsExactly("[Geo].[Geo].[FR]");
            assertThat(rows(world, "SELECT {[Measures].[Amount]} ON 0, Filter([Geo].[Geo].[Country].Members, "
                    + "[Measures].[Amount] > 20) ON 1 FROM [Sales]")).containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]");
        }
    }

    @Test
    void axesLargerThanTheResultLimitFailNamingTheLimit() {
        try (World world = world().config("resultLimit", 3)) {
            MdxAssert.that(world, "SELECT [Geo].[Geo].[Country].Members ON 0, [Year].[Year].[Year].Members ON 1 FROM [Sales]")
                    .fails().withMessageContaining("3");
        }
        try (World world = world().config("resultLimit", 0)) {
            assertThat(rows(world, "SELECT [Geo].[Geo].[Country].Members ON 0, [Year].[Year].[Year].Members ON 1 FROM [Sales]"))
                    .hasSize(2);
        }
    }
}
