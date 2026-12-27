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
package org.eclipse.daanse.olap.itests.common.drillthrough;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * How many facts lie behind a cell: every member of it narrows them to its own, a member standing for
 * everything narrows nothing, and the count matches what a counting measure reads in that same cell.
 *
 * <pre>
 * P \ Q        X      Y      all of Q
 * A1           1      2      2 facts
 * A2           4      --     1 fact
 * B1           8     16      2 facts
 * all of P     3      2      5 facts
 * </pre>
 *
 * The amounts are powers of two so that a cell value names its facts exactly: 5 is A1 and A2 under X, 3 is
 * A1 under X and Y. A drill-through that took one restriction too many or too few would read a different
 * number of rows, and the counting measure in the same cell says what that number has to be.
 *
 * <p>Where the cell is named by a set rather than by one member, its rows are the facts of all of them
 * together and each fact once. Two members of one level, a pair over two hierarchies, and a member together
 * with one of its own descendants are the three shapes that can go wrong differently: the last one would
 * read too many rows if the parts were added instead of joined.
 */
class EveryMemberOfACellNarrowsItsRowsTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("P", d -> d.hierarchy(h -> h.allMember("All P").level("Group").level("Part")))
                    .dimension("Q", d -> d.hierarchy(h -> h.allMember("All Q").level("Kind")))
                    .measure("Amount")
                    .measure("Facts", m -> m.aggregator(AggregatorDef.Standard.COUNT)))
            .build(), store -> store
                    .fact("Sales").at("P", "A", "A1").at("Q", "X").value("Amount", 1).value("Facts", 1).add()
                    .fact("Sales").at("P", "A", "A1").at("Q", "Y").value("Amount", 2).value("Facts", 1).add()
                    .fact("Sales").at("P", "A", "A2").at("Q", "X").value("Amount", 4).value("Facts", 1).add()
                    .fact("Sales").at("P", "B", "B1").at("Q", "X").value("Amount", 8).value("Facts", 1).add()
                    .fact("Sales").at("P", "B", "B1").at("Q", "Y").value("Amount", 16).value("Facts", 1).add()));

    /** The one cell of a query that names a single measure and no axis of its own. */
    private static Cell cell(World world, String mdx) {
        Connection connection = world.connection();
        return connection.execute(connection.parseQuery(mdx)).getCell(new int[] { 0 });
    }

    /** A cell named by a member of each hierarchy has the facts of exactly that crossing. */
    @Test
    void aCellOfTwoMembersHasTheFactsOfTheirCrossing(World world) {
        Cell one = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "WHERE ([P].[A].[A1], [Q].[X])");

        assertThat(one.getValue()).isEqualTo(1.0);
        assertThat(one.getDrillThroughCount()).isEqualTo(1);
    }

    /** A member above narrows to its own descendants, and the rows are all of theirs. */
    @Test
    void aMemberAboveNarrowsToItsDescendants(World world) {
        Cell group = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [P].[A]");

        assertThat(group.getValue()).isEqualTo(7.0);
        assertThat(group.getDrillThroughCount()).isEqualTo(3);
    }

    /** A member standing for everything narrows nothing, so the rows are every fact. */
    @Test
    void aMemberForEverythingNarrowsNothing(World world) {
        Cell all = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE ([P].[All P], [Q].[All Q])");

        assertThat(all.getValue()).isEqualTo(31.0);
        assertThat(all.getDrillThroughCount()).isEqualTo(5);
    }

    /** Naming no member at all is the same as naming the ones that stand for everything. */
    @Test
    void namingNoMemberIsTheSameAsNamingEverything(World world) {
        assertThat(cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]").getDrillThroughCount())
                .isEqualTo(cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                        + "WHERE ([P].[All P], [Q].[All Q])").getDrillThroughCount());
    }

    /** A restriction of one hierarchy holds while the other stands for everything. */
    @Test
    void oneRestrictionHoldsWhileTheOtherStandsForEverything(World world) {
        Cell underX = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Q].[X]");

        assertThat(underX.getValue()).isEqualTo(13.0);
        assertThat(underX.getDrillThroughCount()).isEqualTo(3);
    }

    /** The count of rows is what a counting measure reads in the same cell, cell by cell. */
    @Test
    void theRowCountIsWhatACountingMeasureReads(World world) {
        for (String where : new String[] { " WHERE ([P].[A].[A1], [Q].[X])", " WHERE [P].[A]", " WHERE [Q].[X]",
                " WHERE ([P].[All P], [Q].[All Q])", "" }) {
            Cell amount = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]" + where);
            Cell facts = cell(world, "SELECT {[Measures].[Facts]} ON 0 FROM [Sales]" + where);

            assertThat(amount.getDrillThroughCount())
                    .describedAs("rows behind the cell%s", where.isEmpty() ? " with nothing named" : where)
                    .isEqualTo(((Number) facts.getValue()).intValue());
        }
    }

    /** Two members of one level: the rows are the facts of both, which here is every fact there is. */
    @Test
    void aSetOfTwoGroupsHasTheFactsOfBoth(World world) {
        Cell both = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE {[P].[A], [P].[B]}");

        assertThat(both.getValue()).isEqualTo(31.0);
        assertThat(both.getDrillThroughCount()).isEqualTo(5);
    }

    /** A set of pairs over two hierarchies: the rows are the facts of the pairs and no others. */
    @Test
    void aSetOfPairsHasTheFactsOfThosePairs(World world) {
        Cell pairs = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "WHERE {([P].[A].[A1], [Q].[X]), ([P].[B], [Q].[Y])}");

        assertThat(pairs.getValue()).isEqualTo(17.0);
        assertThat(pairs.getDrillThroughCount()).isEqualTo(2);
    }

    /**
     * A member together with one of its own descendants: the facts of the descendant lie inside those of the
     * member, and each is counted once. Adding the parts would read five rows where there are three.
     */
    @Test
    void aSetThatOverlapsItselfCountsEachFactOnce(World world) {
        Cell overlapping = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "WHERE {[P].[A], [P].[A].[A1]}");

        assertThat(overlapping.getDrillThroughCount()).isEqualTo(3);
    }

    /** Members of two levels that do not overlap: the rows are the two sets joined. */
    @Test
    void aSetOverTwoLevelsHasBothSets(World world) {
        Cell mixed = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "WHERE {[P].[A].[A1], [P].[B]}");

        assertThat(mixed.getDrillThroughCount()).isEqualTo(4);
    }

    /** A set that holds the default member: one of its positions restricts nothing, so every fact is a row. */
    @Test
    void aSetWithTheAllMemberHasEveryFact(World world) {
        Cell all = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE {[P].DefaultMember, [P].[A].[A1]}");

        assertThat(all.getValue()).isEqualTo(31.0);
        assertThat(all.getDrillThroughCount()).isEqualTo(5);
    }

    /** A pair whose first member is the default one restricts only by the second. */
    @Test
    void aPairWithTheAllMemberRestrictsByTheOtherMember(World world) {
        Cell pairs = cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "WHERE {([P].[A].[A1], [Q].[X]), ([P].DefaultMember, [Q].[Y])}");

        assertThat(pairs.getValue()).isEqualTo(19.0);
        assertThat(pairs.getDrillThroughCount()).isEqualTo(3);
    }

    /** A measure in the positions of the set names no rows of its own. */
    @Test
    void aMeasureInTheSetDoesNotNarrowTheRows(World world) {
        Cell both = cell(world, "SELECT {[Q].[X]} ON 0 FROM [Sales] "
                + "WHERE {([P].[A], [Measures].[Amount]), ([P].[B], [Measures].[Amount])}");

        assertThat(both.getValue()).isEqualTo(13.0);
        assertThat(both.getDrillThroughCount()).isEqualTo(3);
    }
}
