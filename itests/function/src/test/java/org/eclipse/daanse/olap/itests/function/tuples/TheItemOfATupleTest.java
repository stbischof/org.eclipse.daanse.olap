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
package org.eclipse.daanse.olap.itests.function.tuples;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Item on a tuple and on a member: the member at a zero-based place, a member as a tuple of one, and the
 * null member outside.
 *
 * <pre>
 * Geo (All Geo) > Country: DE, FR;  Year (All Year) > Year: 2023, 2024
 * </pre>
 */
class TheItemOfATupleTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2024").value("Amount", 5).add());
    }

    private static Object value(World world, String formula) {
        var result = world.run("WITH MEMBER [Measures].[X] AS '" + formula.replace("'", "''")
                + "' SELECT {[Measures].[X]} ON 0 FROM [Sales]");
        return result.view().orElseThrow(() -> new AssertionError(result.failure().orElse(null)))
                .cell(Coord.of(0)).orElseThrow().value();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "CrossJoin([Geo].[Geo].[Country].Members, [Year].[Year].[Year].Members).Item(0).Item(1).UniqueName; [Year].[Year].[2023]",
            "CrossJoin([Geo].[Geo].[Country].Members, [Year].[Year].[Year].Members).Item(3).Item(0).UniqueName; [Geo].[Geo].[FR]",
            "([Geo].[Geo].[DE], [Year].[Year].[2024]).Item(1).UniqueName; [Year].[Year].[2024]",
            "[Geo].[Geo].[DE].Item(0).UniqueName; [Geo].[Geo].[DE]" })
    void itemGivesTheMemberAtItsZeroBasedPlace(String formula, String expected) {
        try (World world = world()) {
            assertThat(value(world, formula)).isEqualTo(expected);
        }
    }

    /**
     * An index outside the tuple gives the null member; its name, unique name and caption are empty in MDX, as in
     * SSAS (both servers), and IsEmpty of the name is true.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "[Geo].[Geo].[DE].Item(1)", "[Geo].[Geo].[DE].Item(-1)",
            "([Geo].[Geo].[DE], [Year].[Year].[2024]).Item(2)", "([Geo].[Geo].[DE], [Year].[Year].[2024]).Item(-1)" })
    void anIndexOutsideGivesTheNullMember(String item) {
        try (World world = world()) {
            assertThat(value(world, item + " IS NULL")).isEqualTo(true);
            assertThat(value(world, item + ".Name")).isNull();
            assertThat(value(world, item + ".UniqueName")).isNull();
            assertThat(value(world, item + ".Caption")).isNull();
            assertThat(value(world, "IsEmpty(" + item + ".Name)")).isEqualTo(true);
            assertThat(value(world, item + ".Properties(\"MEMBER_CAPTION\")")).isNull();
            assertThat(value(world, item + ".Properties(\"KEY\")")).isNull();
        }
    }

    /** The context's nullMemberRepresentation names members on axes and in rowsets, not the null member in MDX. */
    @Test
    void theNameOfTheNullMemberIsEmptyWhateverTheContextCallsIt() {
        try (World world = world().config("nullMemberRepresentation", "(nothing)")) {
            assertThat(value(world, "[Geo].[Geo].[DE].Item(1).UniqueName")).isNull();
            assertThat(value(world, "{}.Item(0).Name")).isNull();
        }
    }

    /**
     * The empty set knows no hierarchy, so its null member is one of no hierarchy (NullSemantics.NullMember). It answers as the
     * null member of a hierarchy does -- an empty name, unique name and caption, as SSAS answers for any null member
     * (both servers) -- instead of failing the whole query (it threw
     * UnsupportedOperationException on .Name).
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "{}.Item(0).Name", "{}.Item(0).UniqueName", "{}.Item(0).Caption", "Len({}.Item(0).Name)" })
    void theItemOfTheEmptySetIsTheNullMemberOfNoHierarchy(String formula) {
        try (World world = world()) {
            assertThat(value(world, formula)).isNull();
            assertThat(value(world, "{}.Item(0) IS NULL")).isEqualTo(true);
        }
    }
}
