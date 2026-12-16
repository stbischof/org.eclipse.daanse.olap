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

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.result.ResultAssertions;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/** NonEmptyCrossJoin leaves the slicer member of a hierarchy without an All member as it is. */
class NonEmptyCrossJoinOverASlicedHierarchyWithoutAllTest {

    @Test
    void aSlicedHierarchyWithoutAllIsCrossJoinedAsIs() {
        try (World world = World.of(Olap.catalog("Shop")
                .description("A shop that sold in Germany in 2024 and in France in 2025.")
                .cube("Sales", c -> c.description("What the shop sold, by country and year.")
                        .dimension("Geo", d -> d.description("The country of a sale.")
                                .hierarchy(h -> h.level("Country")))
                        .dimension("Year", d -> d.description("The year of a sale; there is no total of all years.")
                                .hierarchy(h -> h.noAllMember().level("Year")))
                        .measure("Amount", m -> m.description("The amount of a sale.")))
                .build(), store -> store.fact("Sales").at("Geo", "DE").at("Year", "2024").value("Amount", 1).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2025").value("Amount", 2).add())) {
            // the crossjoin in a measure, as Analyzer puts it in a named set: a hierarchy of the slicer may not be on
            // an axis as well
            assertThatMdx(world.run("WITH MEMBER [Measures].[Pairs] AS 'Count(NonEmptyCrossJoin("
                    + "[Geo].[Geo].[Country].Members, {[Year].[Year].[2024], [Year].[Year].[2025]}))'"
                    + " SELECT {[Measures].[Pairs]} ON 0 FROM [Sales] WHERE [Year].[Year].[2025]"))
                    .cell(ResultAssertions.on("Measures", "Pairs")).hasValue(2);
        }
    }
}
