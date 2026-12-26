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
package org.eclipse.daanse.olap.itests.provider.elements;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.eclipse.daanse.olap.testkit.world.MemberTrace;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * The catalog reader of the provider: the tree of cubes, the calculated members of one cube, parent-child
 * level lists, navigation and name lookup, and what a role narrows.
 *
 * <pre>
 * Geo (All Geo) > Country > City   DE: Berlin, Jena   FR: Paris
 * Org (parent-child): Boss > (Ann > Ada), Bob
 * Sales (Geo, Org) Amount, Twice = Amount*2;  Stock (Geo) OnHand, Half = OnHand/2;  Both = Sales + Stock
 * </pre>
 */
class CatalogReaderTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
            .cube("Sales", c -> c.dimension("Geo")
                    .dimension("Org", d -> d.hierarchy(h -> h.allMember("All Org").level("Employee").parentChild()))
                    .measure("Amount").calculatedMember("Twice", "[Measures].[Amount] * 2"))
            .cube("Stock", c -> c.dimension("Geo").measure("OnHand").calculatedMember("Half", "[Measures].[OnHand] / 2"))
            .virtualCube("Both", v -> v.cube("Sales").cube("Stock").dimension("Geo").measure("Sales", "Amount").measure("Stock", "OnHand")
                    .calculatedMember("Ratio", "[Measures].[Amount] / [Measures].[OnHand]"))
            .role("Germany", r -> r.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                    .topLevel("[Geo].[Geo].[City]").bottomLevel("[Geo].[Geo].[City]")
                    .member("[Geo].[Geo].[DE]", Access.Member.ALL))))
            .build();

    static World shop() {
        return World.of(SHOP, store -> {
            store.fact("Sales").at("Geo", "DE", "Berlin").at("Org", "Boss", "Ann", "Ada").value("Amount", 1).add()
                    .fact("Sales").at("Geo", "DE", "Jena").at("Org", "Boss", "Bob").value("Amount", 2).add()
                    .fact("Sales").at("Geo", "FR", "Paris").at("Org", "Boss", "Ann").value("Amount", 4).add()
                    .fact("Stock").at("Geo", "DE", "Berlin").value("OnHand", 10).add();
        });
    }

    /**
     * The reader of a cube resolves a unique name in that cube: a measure two cubes declare under one name is
     * the cube's own, and a member of a shared dimension belongs to the cube's own use of it, as the
     * relational art looks up in its cube.
     */
    @Test
    void theReaderOfACubeFindsItsOwnMembersByUniqueName() {
        CatalogDef twoCubes = Olap.catalog("Two")
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .cube("Sales", c -> c.dimension("Geo").measure("Amount"))
                .cube("Hidden", c -> c.dimension("Geo").measure("Amount", m -> m.hidden()))
                .build();
        try (World world = World.of(twoCubes, store -> store
                .fact("Sales").at("Geo", "DE").value("Amount", 1).add()
                .fact("Hidden").at("Geo", "DE").value("Amount", 2).add())) {
            Cube hidden = world.cube("Hidden");
            CatalogReader reader = hidden.getCatalogReader(null);

            Member amount = reader.getMemberByUniqueName(Util.parseIdentifier("[Measures].[Amount]"), true);
            assertThat(amount.isVisible()).as("the hidden cube's own Amount").isFalse();
            assertThat(hidden.getMeasures()).contains(amount);

            Member de = reader.getMemberByUniqueName(Util.parseIdentifier("[Geo].[Geo].[DE]"), true);
            assertThat(hidden.getHierarchies()).as("DE of the hidden cube's own use of Geo").contains(de.getHierarchy());
        }
    }

    /** The children of many parents of one hierarchy come from one call to the member source. */
    @Test
    void theChildrenOfManyParentsComeFromOneCallPerHierarchy() {
        try (World world = World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 1).add()
                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 2).add()
                .fact("Sales").at("Geo", "FR", "Paris").value("Amount", 4).add()).tracing()) {
            CatalogReader reader = world.reader();
            Cube sales = world.cube("Sales");
            Member de = (Member) lookup(reader, sales, "[Geo].[Geo].[DE]", DataType.MEMBER);
            Member fr = (Member) lookup(reader, sales, "[Geo].[Geo].[FR]", DataType.MEMBER);
            int before = world.memberTrace().calls().size();

            assertThat(reader.getMemberChildren(List.of(de, fr))).extracting(Member::getName)
                    .containsExactly("Berlin", "Jena", "Paris");
            assertThat(world.memberTrace().callsSince(before)).as("%s", world.memberTrace().describe())
                    .filteredOn(call -> call.ask() == MemberTrace.Ask.CHILDREN)
                    .hasSize(1);
        }
    }

    static Object lookup(CatalogReader reader, Cube cube, String name, DataType type) {
        return reader.lookupCompound(cube, Util.parseIdentifier(name), true, type);
    }

    // ---- 001 the level of a parent-child hierarchy ------------------------------------------------------------

    @Test
    void aParentChildLevelListsAllDepthsInPreorderAsMdxDoes() {
        try (World world = shop()) {
            CatalogReader reader = world.reader();
            Cube sales = world.cube("Sales");
            Hierarchy org = sales.getHierarchies().stream().filter(h -> h.getName().equals("Org")).findFirst().orElseThrow();
            List<Level> levels = reader.getHierarchyLevels(org);
            assertThat(levels.get(1).isParentChild()).as("the second level of a hierarchy with All").isTrue();
            // a level per depth: the second level holds the top depth
            assertThat(reader.getLevelMembers(levels.get(1), false).stream().map(Member::getUniqueName).toList())
                    .containsExactly("[Org].[Org].[Boss]");
            // the model's one level, reached by its name, lists every depth in preorder, as MDX does
            List<String> asked = world.run("SELECT [Org].[Org].[Employee].Members ON 0 FROM [Sales]").view().orElseThrow()
                    .axis(0).orElseThrow().uniqueNames();
            assertThat(asked).containsExactly("[Org].[Org].[Boss]", "[Org].[Org].[Boss].[Ann]",
                    "[Org].[Org].[Boss].[Ann].[Ada]", "[Org].[Org].[Boss].[Bob]");
        }
    }

    // ---- 003 the tree without a role -----------------------------------------------------------------------

    @Test
    void withoutARoleTheReaderShowsEveryCubeWithItsTree() {
        try (World world = shop()) {
            CatalogReader reader = world.reader();
            assertThat(reader.getCubes().stream().map(Cube::getName).toList()).containsExactly("Sales", "Stock", "Both");
            for (Cube cube : reader.getCubes()) {
                assertThat(cube.getDimensions()).as(cube.getName()).isNotEmpty();
                for (Hierarchy hierarchy : cube.getHierarchies()) {
                    assertThat(reader.getHierarchyLevels(hierarchy)).as(hierarchy.getUniqueName()).isNotEmpty();
                }
            }
        }
    }

    // ---- 004 the calculated members of one cube ----------------------------------------------------------------

    @Test
    void theReaderOfACubeNamesOnlyItsOwnCalculatedMembers() {
        try (World world = shop()) {
            for (String[] expected : List.of(new String[] { "Sales", "Twice" }, new String[] { "Stock", "Half" }, new String[] { "Both", "Ratio" })) {
                Cube cube = world.cube(expected[0]);
                List<String> names = cube.getCatalogReader(null).getCalculatedMembers().stream()
                        .filter(m -> !m.getName().startsWith("$")).map(Member::getName).toList();
                assertThat(names).as(expected[0]).containsExactly(expected[1]);
            }
        }
    }

    // ---- 006 navigation ----------------------------------------------------------------------------------------

    @Test
    void theReaderNavigatesChildrenParentsAndHierarchicalOrder() {
        try (World world = shop()) {
            CatalogReader reader = world.reader();
            Cube sales = world.cube("Sales");
            Member de = (Member) lookup(reader, sales, "[Geo].[Geo].[DE]", DataType.MEMBER);
            Member berlin = (Member) lookup(reader, sales, "[Geo].[Geo].[DE].[Berlin]", DataType.MEMBER);
            assertThat(reader.getMemberChildren(de).stream().map(Member::getName).toList()).containsExactly("Berlin", "Jena");
            assertThat(reader.getMemberParent(berlin)).isEqualTo(de);
            assertThat(reader.getMemberParent((Member) lookup(reader, sales, "[Geo].[Geo].[All Geo]", DataType.MEMBER))).isNull();
            assertThat(reader.isDrillable(de)).isTrue();
            assertThat(reader.isDrillable(berlin)).isFalse();
            assertThat(reader.getLevelCardinality(berlin.getLevel(), false, true)).isEqualTo(3);
            assertThat(reader.compareMembersHierarchically(de, berlin)).as("ancestor before descendant").isNegative();
            Member twice = reader.getCalculatedMembers(sales.getHierarchies().get(0)).stream()
                    .filter(m -> m.getName().equals("Twice")).findFirst().orElseThrow();
            Member amount = sales.getMeasures().get(0);
            assertThat(reader.compareMembersHierarchically(amount, twice)).as("a calculated member last").isNegative();
        }
    }

    // ---- 007 names ----------------------------------------------------------------------------------------

    @Test
    void theReaderFindsFormulasSetsAndMembersAndNamesWhatItDoesNotFind() {
        try (World world = shop()) {
            CatalogReader reader = world.reader();
            Cube sales = world.cube("Sales");
            assertThat(lookup(reader, sales, "[Measures].[Twice]", DataType.MEMBER)).isInstanceOf(Member.class);
            assertThat(reader.getMemberByUniqueName(Util.parseIdentifier("[Geo].[Geo].[All Geo].[DE].[Jena]"), true).getName())
                    .isEqualTo("Jena");
            assertThat(reader.getCalculatedMember(Util.parseIdentifier("[Measures].[Twice]"))).isNotNull();
            assertThatThrownBy(() -> reader.getMemberByUniqueName(Util.parseIdentifier("[Geo].[Geo].[DE].[Erfurt]"), true))
                    .hasMessageContaining("Erfurt");
        }
    }

    // ---- 008 a role that sets a band of levels ------------------------------------------------------------------

    @Test
    void aRoleWithABandOfLevelsNamesOnlyThemAndCountsOnlyWhatItSees() {
        try (World world = shop()) {
            CatalogReader reader = world.reader("Germany");
            Cube sales = reader.getCubes().stream().filter(c -> c.getName().equals("Sales")).findFirst().orElseThrow();
            Hierarchy geo = sales.getHierarchies().stream().filter(h -> h.getName().equals("Geo")).findFirst().orElseThrow();
            assertThat(reader.getHierarchyLevels(geo).stream().map(Level::getName).toList()).containsExactly("City");
            Level city = geo.getLevels().stream().filter(l -> l.getName().equals("City")).findFirst().orElseThrow();
            assertThat(reader.getLevelCardinality(city, false, true)).as("Berlin and Jena, not Paris").isEqualTo(2);
        }
    }

    /**
     * Under a role that hides a member of the level, Lead counts only the visible members, across parents too,
     * and gives the null member beyond the level; a range holds only the visible members, and a range written
     * the wrong way round is empty.
     */
    @Test
    void leadAndRangeUnderARoleThatHidesAMemberCountOnlyWhatIsVisible() {
        try (World world = World.of(
                Olap.catalog("Shop").cube("Sales", c -> c
                        .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                        .measure("Amount"))
                        .role("NoJena", r -> r.catalog(Access.Catalog.ALL)
                                .cube("Sales", Access.Cube.ALL, g -> g
                                        .hierarchy("[Geo].[Geo]",
                                                Access.Hierarchy.CUSTOM,
                                                h -> h.member("[Geo].[Geo].[DE]",
                                                        Access.Member.ALL)
                                                        .member("[Geo].[Geo].[DE].[Jena]",
                                                                Access.Member.NONE)
                                                        .member("[Geo].[Geo].[FR]",
                                                                Access.Member.ALL))))
                        .build(), store -> store
                                .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 1).add()
                                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 2).add()
                                .fact("Sales").at("Geo", "DE", "Munich").value("Amount", 4).add()
                                .fact("Sales").at("Geo", "FR", "Paris").value("Amount", 8).add())) {
            Function<String, String> name = expression -> {
                var run = world.run("WITH MEMBER [Measures].[N] AS '" + expression + "'"
                        + " SELECT {[Measures].[N]} ON 0 FROM [Sales]", "NoJena");
                return String.valueOf(run.view().orElseThrow(() -> new AssertionError(run.describeFailure()))
                        .cell(Coord.of(0)).orElseThrow().value());
            };
            Assertions.assertThat(name.apply("[Geo].[Geo].[DE].[Berlin].Lead(1).Name"))
                    .isEqualTo("Munich");
            Assertions.assertThat(name.apply("[Geo].[Geo].[DE].[Munich].Lead(1).Name"))
                    .as("across the parent").isEqualTo("Paris");
            Assertions.assertThat(
                    name.apply("IIf([Geo].[Geo].[FR].[Paris].Lead(1) IS NULL, \"null member\", \"a member\")"))
                    .as("beyond the level").isEqualTo("null member");
            Assertions.assertThat(
                    name.apply("SetToStr([Geo].[Geo].[DE].[Berlin] : [Geo].[Geo].[FR].[Paris])"))
                    .isEqualTo("{[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[DE].[Munich], [Geo].[Geo].[FR].[Paris]}");
            // the operator turns a range written the wrong way round, as Mondrian does ...
            Assertions.assertThat(
                    name.apply("Count([Geo].[Geo].[FR].[Paris] : [Geo].[Geo].[DE].[Berlin])"))
                    .as("the operator").isEqualTo("3");
            // ... because the reader itself answers such a range with nothing
            var reader = world.reader("NoJena");
            Level city = reader.getCubes().get(0).getDimensions().stream()
                    .filter(d -> d.getName().equals("Geo")).findFirst().orElseThrow().getHierarchies().get(0).getLevels().get(2);
            List<Member> cities = reader.getLevelMembers(city, false);
            Assertions.assertThat(cities).extracting(Member::getName)
                    .containsExactly("Berlin", "Munich", "Paris");
            List<Member> reversed = new ArrayList<>();
            reader.getMemberRange(city, cities.get(2), cities.get(0), reversed);
            Assertions.assertThat(reversed).as("the reader, the wrong way round").isEmpty();
            List<Member> forward = new ArrayList<>();
            reader.getMemberRange(city, cities.get(0), cities.get(2), forward);
            Assertions.assertThat(forward).extracting(Member::getName)
                    .containsExactly("Berlin", "Munich", "Paris");
        }
    }
}
