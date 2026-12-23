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
package org.eclipse.daanse.olap.itests.function.slicing;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Set.Item outside the set: a negative, too large or NULL index, an empty set and a name that matches
 * nothing give the null member (or the null tuple, whose first member is the null member) -- whose name is empty in MDX, as in SSAS.
 *
 * <pre>
 * Geo (All Geo) > Country: DE, FR;  Year (All Year) > Year: 2024
 * </pre>
 */
class AnItemOutsideASetTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").at("Year", "2024").value("Amount", 1).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2024").value("Amount", 2).add());
    }

    private static Object value(World world, String formula) {
        var result = world.run("WITH MEMBER [Measures].[X] AS '" + formula.replace("'", "''")
                + "' SELECT {[Measures].[X]} ON 0 FROM [Sales]");
        return result.view().orElseThrow(() -> new AssertionError(result.describeFailure()))
                .cell(Coord.of(0)).orElseThrow().value();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "{[Geo].[Geo].[DE], [Geo].[Geo].[FR]}.Item(-1).Name",
            "{[Geo].[Geo].[DE], [Geo].[Geo].[FR]}.Item(2).Name",
            "Filter([Geo].[Geo].[Country].Members, 1 = 0).Item(0).Name",
            "{[Geo].[Geo].[DE], [Geo].[Geo].[FR]}.Item(\"Nowhere\").Name",
            "CrossJoin({[Geo].[Geo].[DE]}, {[Year].[Year].[2024]}).Item(5).Item(0).Name",
            "CrossJoin({[Geo].[Geo].[DE]}, {[Year].[Year].[2024]}).Item(\"Nowhere\", \"Never\").Item(0).Name" })
    void anIndexOutsideTheSetGivesTheNullMember(String formula) {
        try (World world = world()) {
            assertThat(value(world, formula)).isNull();
        }
    }

    /** Item(NULL) is Item(0), for a set of members and a set of tuples alike, as in SSAS. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "{[Geo].[Geo].[DE], [Geo].[Geo].[FR]}.Item(NULL).Name",
            "CrossJoin({[Geo].[Geo].[DE]}, {[Year].[Year].[2024]}).Item(NULL).Item(0).Name" })
    void aNullIndexIsTheFirstElement(String formula) {
        try (World world = world()) {
            assertThat(value(world, formula)).isEqualTo("DE");
        }
    }
}
