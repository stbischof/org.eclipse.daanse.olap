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
package org.eclipse.daanse.olap.itests.provider.access.roles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * What a role lets through: hierarchies of one dimension, measures, inherited access, and sets of members.
 *
 * <pre>
 * Sales: Geo (All Geo) > Country DE, FR, IT;  Time: Calendar (All) > Year 2024, Fiscal (All) > FYear F24;
 *        Amount, Units
 * roles: Calendar (Time.Fiscal NONE), Units (Measures CUSTOM: Units only), Some (Geo CUSTOM: DE, FR), All (catalog ALL)
 * </pre>
 */
class WhatARoleLetsThroughTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Time", d -> d.hierarchy("Calendar", h -> h.allMember("All Calendar").level("Year"))
                        .hierarchy("Fiscal", h -> h.allMember("All Fiscal").level("FYear")))
                .measure("Amount").measure("Units"))
                .role("Calendar", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.CUSTOM, g -> g
                        .dimension("Geo", Access.Cube.ALL).dimension("Measures", Access.Cube.ALL)
                        .hierarchy("[Time].[Calendar]", Access.Hierarchy.ALL).hierarchy("[Time].[Fiscal]", Access.Hierarchy.NONE)))
                .role("Units", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.CUSTOM, g -> g
                        .dimension("Geo", Access.Cube.ALL).dimension("Time", Access.Cube.ALL)
                        .hierarchy("[Measures]", Access.Hierarchy.CUSTOM, h -> h.member("[Measures].[Units]", Access.Member.ALL))))
                .role("Some", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL)
                                .member("[Geo].[Geo].[DE]", Access.Member.ALL).member("[Geo].[Geo].[FR]", Access.Member.ALL))))
                .role("SomeFull", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.FULL)
                                .member("[Geo].[Geo].[DE]", Access.Member.ALL).member("[Geo].[Geo].[FR]", Access.Member.ALL))))
                .role("All", r -> r.catalog(Access.Catalog.ALL))
                .build(), store -> store
                        .fact("Sales").at("Geo", "DE").atHierarchy("Time", "Calendar", "2024").atHierarchy("Time", "Fiscal", "F24")
                        .value("Amount", 10).value("Units", 1).add()
                        .fact("Sales").at("Geo", "FR").atHierarchy("Time", "Calendar", "2024").atHierarchy("Time", "Fiscal", "F24")
                        .value("Amount", 20).value("Units", 2).add()
                        .fact("Sales").at("Geo", "IT").atHierarchy("Time", "Calendar", "2024").atHierarchy("Time", "Fiscal", "F24")
                        .value("Amount", 40).value("Units", 4).add());
    }

    private static List<String> axis(World world, String mdx, String role) {
        var outcome = world.run(mdx, role);
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.failure().orElse(null))).axis(0).orElseThrow().uniqueNames();
    }

    @Test
    void ofTwoHierarchiesOfADimensionOnlyTheOpenOneIsThere() {
        try (World world = world()) {
            var reader = world.connection("Calendar").getCatalogReader();
            Dimension time = reader.getCubeDimensions(reader.getCubes().get(0)).stream()
                    .filter(d -> d.getName().equals("Time")).findFirst().orElseThrow();
            assertThat(reader.getDimensionHierarchies(time)).extracting(Hierarchy::getName).containsExactly("Calendar");
            // nor can the hidden one be named: no empty axis, a name the role does not know
            var hidden = world.run("SELECT [Time].[Fiscal].[FYear].Members ON 0 FROM [Sales]", "Calendar");
            assertThat(hidden.failure()).as("the hidden hierarchy is not nameable").isPresent();
            assertThat(hidden.failure().orElseThrow().getMessage()).contains("Fiscal").doesNotContain("Failed to parse");
            assertThat(axis(world, "SELECT [Time].[Calendar].[Year].Members ON 0 FROM [Sales]", "Calendar"))
                    .containsExactly("[Time].[Calendar].[2024]");
        }
    }

    @Test
    void aCustomMeasuresGrantListsOnlyItsMeasures() {
        try (World world = world()) {
            assertThat(axis(world, "SELECT [Measures].Members ON 0 FROM [Sales]", "All"))
                    .containsExactly("[Measures].[Amount]", "[Measures].[Units]");
            assertThat(axis(world, "SELECT [Measures].Members ON 0 FROM [Sales]", "Units")).containsExactly("[Measures].[Units]");
        }
    }

    @Test
    void withoutAGrantOfItsOwnAnElementInheritsAll() {
        try (World world = world()) {
            assertThat(axis(world, "SELECT [Geo].[Geo].[Country].Members ON 0 FROM [Sales]", "All"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]", "[Geo].[Geo].[IT]");
        }
    }

    @Test
    void setsBuiltUnderARoleHoldOnlyVisibleMembers() {
        try (World world = world()) {
            assertThat(axis(world, "SELECT [Geo].[Geo].[All Geo].Children ON 0 FROM [Sales]", "Some"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]");
            assertThat(axis(world, "SELECT Filter([Geo].[Geo].[Country].Members, [Measures].[Amount] > 0) ON 0 FROM [Sales]", "Some"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]");
            assertThat(axis(world, "SELECT NON EMPTY CrossJoin([Geo].[Geo].[Country].Members, {[Measures].[Amount]}) ON 0 FROM [Sales]", "Some"))
                    .hasSize(2);
        }
    }

    private static World threeLevels() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("Region").level("City")))
                .measure("Amount"))
                .role("ChildFirst", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h
                                .member("[Geo].[Geo].[DE].[East]", Access.Member.ALL)
                                .member("[Geo].[Geo].[DE]", Access.Member.CUSTOM))))
                .role("ParentFirst", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h
                                .member("[Geo].[Geo].[DE]", Access.Member.CUSTOM)
                                .member("[Geo].[Geo].[DE].[East]", Access.Member.ALL))))
                .build(), store -> store
                        .fact("Sales").at("Geo", "DE", "East", "Berlin").value("Amount", 1).add()
                        .fact("Sales").at("Geo", "DE", "East", "Jena").value("Amount", 2).add());
    }

    /**
     * A later grant on a parent replaces the grants below it, so the child granted first is gone; granted the
     * other way round the child stays. Order matters, as in Mondrian.
     */
    @Test
    void aLaterGrantOnTheParentReplacesTheGrantOnTheChild() {
        try (World world = threeLevels()) {
            assertThatMdx(world.run("SELECT {[Geo].[Geo].[DE].[East]} ON 0 FROM [Sales]", "ChildFirst"))
                    .fails().withMessageContaining("not found");
            assertThatMdx(world.run("SELECT {[Geo].[Geo].[DE].[East].[Berlin]} ON 0 FROM [Sales]", "ChildFirst"))
                    .fails().withMessageContaining("not found");
            assertThat(axis(world, "SELECT [Geo].[Geo].[DE].[East].Children ON 0 FROM [Sales]", "ParentFirst"))
                    .containsExactly("[Geo].[Geo].[DE].[East].[Berlin]", "[Geo].[Geo].[DE].[East].[Jena]");
        }
    }

    private static World tree() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("Region").level("City")))
                .measure("Amount"))
                .role("Tree", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h
                                .member("[Geo].[Geo].[DE]", Access.Member.ALL)
                                .member("[Geo].[Geo].[DE].[East].[Jena]", Access.Member.NONE))))
                .build(), store -> store
                        .fact("Sales").at("Geo", "DE", "East", "Berlin").value("Amount", 1).add()
                        .fact("Sales").at("Geo", "DE", "East", "Jena").value("Amount", 2).add()
                        .fact("Sales").at("Geo", "DE", "North", "Hamburg").value("Amount", 4).add()
                        .fact("Sales").at("Geo", "FR", "West", "Paris").value("Amount", 8).add());
    }

    /**
     * A granted member is open with everything below it except what is closed by name; its ancestors are open so
     * that it can be reached; a member without grant and without an open descendant cannot be named. Every way of
     * listing members gives exactly the open ones, in the order of the hierarchy, the same each time.
     */
    @Test
    void aGrantOpensTheMemberAndWhatIsBelowExceptWhatIsClosedByName() {
        try (World world = tree()) {
            List<String> open = List.of("[Geo].[Geo].[All Geo]", "[Geo].[Geo].[DE]", "[Geo].[Geo].[DE].[East]",
                    "[Geo].[Geo].[DE].[East].[Berlin]", "[Geo].[Geo].[DE].[North]", "[Geo].[Geo].[DE].[North].[Hamburg]");
            for (int round = 0; round < 2; round++) {
                assertThat(axis(world, "SELECT [Geo].[Geo].Members ON 0 FROM [Sales]", "Tree")).as("Members, round " + round)
                        .containsExactlyElementsOf(open);
                assertThat(axis(world, "SELECT [Geo].[Geo].AllMembers ON 0 FROM [Sales]", "Tree")).as("AllMembers")
                        .containsExactlyElementsOf(open);
            }
            assertThat(axis(world, "SELECT [Geo].[Geo].[City].Members ON 0 FROM [Sales]", "Tree"))
                    .containsExactly("[Geo].[Geo].[DE].[East].[Berlin]", "[Geo].[Geo].[DE].[North].[Hamburg]");
            assertThat(axis(world, "SELECT [Geo].[Geo].[DE].[East].Children ON 0 FROM [Sales]", "Tree"))
                    .containsExactly("[Geo].[Geo].[DE].[East].[Berlin]");
            assertThat(axis(world, "SELECT [Geo].[Geo].[All Geo].Children ON 0 FROM [Sales]", "Tree"))
                    .containsExactly("[Geo].[Geo].[DE]");
            assertThat(axis(world, "SELECT {[Geo].[Geo].[All Geo]} ON 0 FROM [Sales]", "Tree"))
                    .containsExactly("[Geo].[Geo].[All Geo]");
            assertThatMdx(world.run("SELECT {[Geo].[Geo].[DE].[East].[Jena]} ON 0 FROM [Sales]", "Tree"))
                    .fails().withMessageContaining("Jena");
            assertThatMdx(world.run("SELECT {[Geo].[Geo].[FR]} ON 0 FROM [Sales]", "Tree"))
                    .fails().withMessageContaining("FR");
        }
    }

    private static World orgTree() {
        return World.of(Olap.catalog("HR")
                .dimension("Org", d -> d.hierarchy(h -> h.allMember("All Org").level("Employee").parentChild()))
                .cube("Pay", c -> c.dimension("Org").measure("Salary"))
                .role("Team", r -> r.catalog(Access.Catalog.ALL).cube("Pay", Access.Cube.ALL, g -> g
                        .hierarchy("[Org].[Org]", Access.Hierarchy.CUSTOM, h -> h
                                .member("[Org].[Org].[Ann].[Bob]", Access.Member.ALL)
                                .member("[Org].[Org].[Ann].[Bob].[Cid]", Access.Member.NONE))))
                .build(), store -> store
                        .fact("Pay").at("Org", "Ann").value("Salary", 100).add()
                        .fact("Pay").at("Org", "Ann", "Bob").value("Salary", 50).add()
                        .fact("Pay").at("Org", "Ann", "Bob", "Cid").value("Salary", 20).add()
                        .fact("Pay").at("Org", "Ann", "Bob", "Dot").value("Salary", 10).add()
                        .fact("Pay").at("Org", "Ann", "Dan").value("Salary", 30).add()
                        .fact("Pay").at("Org", "Eve").value("Salary", 70).add());
    }

    /**
     * In a parent-child hierarchy the same holds: Bob is open with Dot below him but not Cid, Ann is open as his
     * ancestor, Dan and Eve cannot be named; every list gives the open members in the order of the tree.
     */
    @Test
    void inAParentChildHierarchyAGrantOpensTheMemberAndWhatIsBelowExceptWhatIsClosed() {
        try (World world = orgTree()) {
            List<String> open = List.of("[Org].[Org].[All Org]", "[Org].[Org].[Ann]", "[Org].[Org].[Ann].[Bob]",
                    "[Org].[Org].[Ann].[Bob].[Dot]");
            for (int round = 0; round < 2; round++) {
                assertThat(axis(world, "SELECT [Org].[Org].Members ON 0 FROM [Pay]", "Team")).as("Members, round " + round)
                        .containsExactlyElementsOf(open);
                assertThat(axis(world, "SELECT [Org].[Org].AllMembers ON 0 FROM [Pay]", "Team")).as("AllMembers")
                        .containsExactlyElementsOf(open);
            }
            assertThat(axis(world, "SELECT [Org].[Org].[Employee].Members ON 0 FROM [Pay]", "Team"))
                    .containsExactlyElementsOf(open.subList(1, 4));
            assertThat(axis(world, "SELECT [Org].[Org].[Ann].Children ON 0 FROM [Pay]", "Team"))
                    .containsExactly("[Org].[Org].[Ann].[Bob]");
            assertThat(axis(world, "SELECT {[Org].[Org].[All Org]} ON 0 FROM [Pay]", "Team"))
                    .containsExactly("[Org].[Org].[All Org]");
            assertThatMdx(world.run("SELECT {[Org].[Org].[Ann].[Bob].[Cid]} ON 0 FROM [Pay]", "Team"))
                    .fails().withMessageContaining("Cid");
            assertThatMdx(world.run("SELECT {[Org].[Org].[Eve]} ON 0 FROM [Pay]", "Team"))
                    .fails().withMessageContaining("Eve");
        }
    }

    /** TopCount chooses among the visible members: IT, the largest, is hidden, so FR comes first. */
    @Test
    void topCountChoosesAmongTheVisibleMembers() {
        try (World world = world()) {
            assertThat(axis(world, "SELECT TopCount([Geo].[Geo].[Country].Members, 1, [Measures].[Amount]) ON 0"
                    + " FROM [Sales]", "Some")).containsExactly("[Geo].[Geo].[FR]");
            assertThat(axis(world, "SELECT TopCount([Geo].[Geo].[Country].Members, 3, [Measures].[Amount]) ON 0"
                    + " FROM [Sales]", "Some")).containsExactly("[Geo].[Geo].[FR]", "[Geo].[Geo].[DE]");
        }
    }

    /**
     * Aggregate over the children adds the visible ones only, under a partial and under a full rollup alike; the
     * full rollup shows only in the value of the parent itself.
     */
    @Test
    void aggregateOverTheChildrenAddsOnlyTheVisibleOnesWhateverTheRollup() {
        String mdx = "WITH MEMBER [Measures].[Kids] AS 'Aggregate([Geo].[Geo].[All Geo].Children, [Measures].[Amount])'"
                + " MEMBER [Measures].[Top] AS '([Geo].[Geo].[All Geo], [Measures].[Amount])'"
                + " SELECT {[Measures].[Kids], [Measures].[Top]} ON 0 FROM [Sales]";
        try (World world = world()) {
            assertThatMdx(world.run(mdx, "Some")).cell(on("Measures", "Kids")).hasNumber(30);
            assertThatMdx(world.run(mdx, "Some")).cell(on("Measures", "Top")).hasNumber(30);
            assertThatMdx(world.run(mdx, "SomeFull")).cell(on("Measures", "Kids")).hasNumber(30);
            assertThatMdx(world.run(mdx, "SomeFull")).cell(on("Measures", "Top")).hasNumber(70);
        }
    }

    @Test
    void twoConnectionsWithDifferentRolesEachSeeTheirOwnWhateverTheOrder() {
        try (World world = world()) {
            String mdx = "SELECT [Geo].[Geo].[Country].Members ON 0 FROM [Sales]";
            assertThat(axis(world, mdx, "Some")).hasSize(2);
            assertThat(axis(world, mdx, "All")).hasSize(3);
            assertThat(axis(world, mdx, "Some")).hasSize(2);
        }
    }

    /**
     * One shared dimension Geo used by the cubes North and South; the role Split closes it in North and opens
     * it in South, the role Bare has a custom catalog and no grant on any cube.
     */
    private static World twoCubes() {
        return World.of(Olap.catalog("Shop")
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .cube("North", c -> c.dimension("Geo", "Geo").measure("Amount"))
                .cube("South", c -> c.dimension("Geo", "Geo").measure("Amount"))
                .role("Split", r -> r.catalog(Access.Catalog.ALL)
                        .cube("North", Access.Cube.ALL, g -> g.hierarchy("[Geo].[Geo]", Access.Hierarchy.NONE))
                        .cube("South", Access.Cube.ALL, g -> g.hierarchy("[Geo].[Geo]", Access.Hierarchy.ALL)))
                .role("Bare", r -> r.catalog(Access.Catalog.CUSTOM))
                .role("EachItsMeasures", r -> r.catalog(Access.Catalog.NONE)
                        .cube("North", Access.Cube.CUSTOM, g -> g.hierarchy("[Geo].[Geo]", Access.Hierarchy.ALL)
                                .hierarchy("[Measures]", Access.Hierarchy.ALL))
                        .cube("South", Access.Cube.CUSTOM, g -> g.hierarchy("[Geo].[Geo]", Access.Hierarchy.ALL)
                                .hierarchy("[Measures]", Access.Hierarchy.ALL)))
                .role("NorthMeasuresOnly", r -> r.catalog(Access.Catalog.NONE)
                        .cube("North", Access.Cube.CUSTOM, g -> g.hierarchy("[Measures]", Access.Hierarchy.ALL))
                        .cube("South", Access.Cube.CUSTOM, g -> g.hierarchy("[Measures]", Access.Hierarchy.NONE)))
                .role("SouthMeasuresOnly", r -> r.catalog(Access.Catalog.NONE)
                        .cube("North", Access.Cube.CUSTOM, g -> g.hierarchy("[Measures]", Access.Hierarchy.NONE))
                        .cube("South", Access.Cube.CUSTOM, g -> g.hierarchy("[Measures]", Access.Hierarchy.ALL)))
                .build(), store -> store
                        .fact("North").at("Geo", "DE").value("Amount", 1).add()
                        .fact("South").at("Geo", "DE").value("Amount", 2).add());
    }

    @Test
    void aSharedDimensionFollowsTheGrantOfEachCube() {
        try (World world = twoCubes()) {
            var north = world.run("SELECT {[Geo].[Geo].DefaultMember} ON 0 FROM [North]", "Split");
            assertThat(north.succeeded()).as(north.toString()).isFalse();
            assertThat(north.describeFailure()).contains("Geo").doesNotContain("Failed to parse");
            assertThat(axis(world, "SELECT {[Geo].[Geo].DefaultMember} ON 0 FROM [South]", "Split"))
                    .containsExactly("[Geo].[Geo].[All Geo]");
        }
    }

    /**
     * The measures of each cube are a hierarchy of their own, though every cube names it [Measures]: a grant
     * on the measures of one cube says nothing about another's, whichever cube is granted first (in Mondrian
     * a cube's measures dimension equals only itself).
     */
    @Test
    void theMeasuresOfEachCubeFollowTheGrantOfThatCube() {
        try (World world = twoCubes()) {
            for (String cube : List.of("North", "South")) {
                assertThat(axis(world, "SELECT {[Measures].Members} ON 0 FROM [" + cube + "]", "EachItsMeasures"))
                        .as(cube).containsExactly("[Measures].[Amount]");
            }
            assertThat(axis(world, "SELECT {[Measures].Members} ON 0 FROM [North]", "NorthMeasuresOnly"))
                    .containsExactly("[Measures].[Amount]");
            var closed = world.run("SELECT {[Measures].Members} ON 0 FROM [South]", "NorthMeasuresOnly");
            assertThat(closed.succeeded()).as(closed.toString()).isFalse();
            assertThat(closed.describeFailure()).contains("Measures").doesNotContain("Failed to parse");
            assertThat(axis(world, "SELECT {[Measures].Members} ON 0 FROM [South]", "SouthMeasuresOnly"))
                    .containsExactly("[Measures].[Amount]");
            var closedToo = world.run("SELECT {[Measures].Members} ON 0 FROM [North]", "SouthMeasuresOnly");
            assertThat(closedToo.succeeded()).as(closedToo.toString()).isFalse();
        }
    }

    /** A custom catalog hands nothing down: without a grant of its own a cube stays closed. */
    @Test
    void customIsNotInherited() {
        try (World world = twoCubes()) {
            var outcome = world.run("SELECT {[Measures].[Amount]} ON 0 FROM [North]", "Bare");
            assertThat(outcome.succeeded()).as(outcome.toString()).isFalse();
            assertThat(outcome.describeFailure()).contains("North").doesNotContain("Failed to parse");
        }
    }

    /**
     * TopCount under a role chooses among the visible members and fills its free places with visible empty ones,
     * never with a hidden member that has a larger value: FR 20, DE 10, then ES without facts, not IT 40.
     */
    @Test
    void topCountFillsItsFreePlacesWithVisibleEmptyMembers() {
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country"))).measure("Amount"))
                .role("WithEmpty", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.ALL, g -> g
                        .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h.rollup(Access.Rollup.PARTIAL)
                                .member("[Geo].[Geo].[DE]", Access.Member.ALL).member("[Geo].[Geo].[FR]", Access.Member.ALL)
                                .member("[Geo].[Geo].[ES]", Access.Member.ALL))))
                .build(), store -> {
                    store.fact("Sales").at("Geo", "DE").value("Amount", 10).add()
                            .fact("Sales").at("Geo", "FR").value("Amount", 20).add()
                            .fact("Sales").at("Geo", "IT").value("Amount", 40).add();
                    store.members("Geo").add("ES");
                })) {
            assertThat(axis(world, "SELECT TopCount([Geo].[Geo].[Country].Members, 3, [Measures].[Amount]) ON 0 FROM [Sales]",
                    "WithEmpty")).containsExactly("[Geo].[Geo].[FR]", "[Geo].[Geo].[DE]", "[Geo].[Geo].[ES]");
        }
    }
}
