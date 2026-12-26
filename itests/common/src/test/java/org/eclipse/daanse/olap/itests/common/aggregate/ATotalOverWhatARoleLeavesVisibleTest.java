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
package org.eclipse.daanse.olap.itests.common.aggregate;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A total over the children a role leaves visible.
 *
 * <pre>
 * P        Sold   buyers
 * A           5   {1}
 * B           7   {2}
 * C          11   {3, 4}        hidden from the role
 * all        23   four          twelve and two for the role
 * </pre>
 *
 * The role may see A and B. A total over the children it can name must then read twelve, never twenty-three
 * and never the eleven of the one it cannot name. The hidden member carries both a larger amount and buyers
 * of its own, so a cell that reached past the role would be wrong in a way both measures show.
 */
class ATotalOverWhatARoleLeavesVisibleTest {

    private static CatalogDef catalog(Access.Rollup rollup) {
        return Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("P", d -> d.hierarchy(h -> h.allMember("All P").level("Kind")))
                        .measure("Sold")
                        .measure("buyers", "Buyers",
                                m -> m.aggregator(AggregatorDef.Standard.DISTINCT_COUNT)))
                .role("Two", r -> r.catalog(Access.Catalog.CUSTOM)
                        .cube("Sales", Access.Cube.ALL, g -> g
                                .hierarchy("[P].[P]", Access.Hierarchy.CUSTOM, h -> h
                                        .rollup(rollup)
                                        .member("[P].[P].[A]", Access.Member.ALL)
                                        .member("[P].[P].[B]", Access.Member.ALL))))
                .build();
    }

    private static World world(Access.Rollup rollup) {
        return World.of(catalog(rollup), store -> store
                .fact("Sales").at("P", "A").value("Sold", 5).value("Buyers", 1).add()
                .fact("Sales").at("P", "B").value("Sold", 7).value("Buyers", 2).add()
                .fact("Sales").at("P", "C").value("Sold", 11).value("Buyers", 3).add()
                .fact("Sales").at("P", "C").value("Sold", 0).value("Buyers", 4).add());
    }

    private static final String MEASURES = "{[Measures].[Sold], [Measures].[Buyers]}";

    /** Without a role the whole hierarchy is there, which the role's numbers have to differ from. */
    @Test
    void withoutARoleTheWholeHierarchyIsThere() {
        try (World world = world(Access.Rollup.PARTIAL)) {
            assertThatMdx(world.run("SELECT " + MEASURES + " ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Sold")).hasValue(23);
            assertThatMdx(world.run("SELECT " + MEASURES + " ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Buyers")).hasValue(4);
        }
    }

    /** Under the role only the two it may see are children at all. */
    @Test
    void underTheRoleOnlyTwoAreChildren() {
        try (World world = world(Access.Rollup.PARTIAL)) {
            assertThatMdx(world.run("SELECT " + MEASURES + " ON 0, "
                    + "[P].[P].[All P].Children ON 1 FROM [Sales]", "Two")).rows().hasNames("A", "B");
        }
    }

    /** A set of exactly those two in the slicer reads their twelve, not the whole. */
    @Test
    void aSetOfThoseTwoInTheSlicerReadsTwelve() {
        try (World world = world(Access.Rollup.PARTIAL)) {
            String mdx = "SELECT " + MEASURES + " ON 0 FROM [Sales] "
                    + "WHERE {[P].[P].[A], [P].[P].[B]}";

            assertThatMdx(world.run(mdx, "Two")).cell(on("Measures", "Sold")).hasValue(12);
            assertThatMdx(world.run(mdx, "Two")).cell(on("Measures", "Buyers")).hasValue(2);
        }
    }

    /** A total over the children the role can name reads the same twelve. */
    @Test
    void aTotalOverTheVisibleChildrenReadsTwelve() {
        try (World world = world(Access.Rollup.PARTIAL)) {
            String mdx = "WITH MEMBER [P].[Seen] AS 'Aggregate([P].[P].[All P].Children)' "
                    + "SELECT " + MEASURES + " ON 0, {[P].[Seen]} ON 1 FROM [Sales]";

            assertThatMdx(world.run(mdx, "Two")).cell("Seen", "Sold").hasValue(12);
            assertThatMdx(world.run(mdx, "Two")).cell("Seen", "Buyers").hasValue(2);
        }
    }

    /** With a part rolled up, the member above them shows their twelve and not the whole. */
    @Test
    void withAPartRolledUpTheMemberAboveShowsTwelve() {
        try (World world = world(Access.Rollup.PARTIAL)) {
            assertThatMdx(world.run("SELECT " + MEASURES + " ON 0 FROM [Sales]", "Two"))
                    .cell(on("Measures", "Sold")).hasValue(12);
        }
    }

    /** Where nothing is rolled up over a hidden part, the member above has nothing to show. */
    @Test
    void whereNothingIsRolledUpTheMemberAboveShowsNothing() {
        try (World world = world(Access.Rollup.HIDDEN)) {
            assertThatMdx(world.run("SELECT " + MEASURES + " ON 0 FROM [Sales]", "Two"))
                    .cell(on("Measures", "Sold")).isEmpty();
        }
    }

    /** Even then, a total over the children it can name still reads their twelve. */
    @Test
    void evenThenATotalOverTheVisibleChildrenReadsTwelve() {
        try (World world = world(Access.Rollup.HIDDEN)) {
            String mdx = "WITH MEMBER [P].[Seen] AS 'Aggregate([P].[P].[All P].Children)' "
                    + "SELECT " + MEASURES + " ON 0, {[P].[Seen]} ON 1 FROM [Sales]";

            assertThatMdx(world.run(mdx, "Two")).cell("Seen", "Sold").hasValue(12);
            assertThatMdx(world.run(mdx, "Two")).cell("Seen", "Buyers").hasValue(2);
        }
    }

    /** A total that names the member it may not see does not reach its facts through that name. */
    @Test
    void aTotalNamingTheHiddenMemberDoesNotReachIt() {
        try (World world = world(Access.Rollup.PARTIAL)) {
            String mdx = "WITH MEMBER [P].[Reach] AS "
                    + "'Aggregate({[P].[P].[A], [P].[P].[B], [P].[P].[C]})' "
                    + "SELECT " + MEASURES + " ON 0, {[P].[Reach]} ON 1 FROM [Sales]";

            QueryOutcome outcome = world.run(mdx, "Two");
            if (!outcome.succeeded()) {
                return; // refusing the name outright is the other honest answer
            }
            assertThatMdx(outcome).cell("Reach", "Sold").hasValue(12);
            assertThatMdx(outcome).cell("Reach", "Buyers").hasValue(2);
        }
    }
}
