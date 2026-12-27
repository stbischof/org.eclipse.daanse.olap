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
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * In a hierarchy where a member is the parent of another, a cell holds the whole team below it -- and so do
 * the rows behind that cell.
 *
 * <pre>
 * Employee        own   cell    facts behind the cell
 * Ann               1    15     4   (Ann, Bob, Cid, Dan)
 * ├─ Bob            2     6     2   (Bob, Cid)
 * │  └─ Cid         4     4     1
 * └─ Dan            8     8     1
 * Eve              16    16     1
 * All              --    31     5
 * </pre>
 *
 * The amounts are powers of two, so the value of a cell names the facts behind it exactly: fifteen is Ann
 * with her three, six is Bob with Cid. A drill-through that stopped at the member itself would read one row
 * for Ann where there are four, and one that reached too far would read five.
 */
class TheRowsOfAManagerAreTheWholeTeamsTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("HR")
            .cube("HR", c -> c
                    .dimension("Employee", d -> d.hierarchy(h -> h.parentChild().level("Employee")))
                    .measure("Salary"))
            .build(), store -> store
                    .fact("HR").at("Employee", "Ann").value("Salary", 1).add()
                    .fact("HR").at("Employee", "Ann", "Bob").value("Salary", 2).add()
                    .fact("HR").at("Employee", "Ann", "Bob", "Cid").value("Salary", 4).add()
                    .fact("HR").at("Employee", "Ann", "Dan").value("Salary", 8).add()
                    .fact("HR").at("Employee", "Eve").value("Salary", 16).add()));

    private static Cell cell(World world, String where) {
        Connection connection = world.connection();
        String mdx = "SELECT {[Measures].[Salary]} ON 0 FROM [HR]" + where;
        return connection.execute(connection.parseQuery(mdx)).getCell(new int[] { 0 });
    }

    /** A manager's cell holds the team, and the rows behind it are the team's facts. */
    @Test
    void aManagersRowsAreTheWholeTeams(World world) {
        Cell ann = cell(world, " WHERE [Employee].[Employee].[Ann]");

        assertThat(ann.getValue()).isEqualTo(15.0);
        assertThat(ann.canDrillThrough()).isTrue();
        assertThat(ann.getDrillThroughCount()).isEqualTo(4);
    }

    /** One step down the team is smaller, and so is the count. */
    @Test
    void oneStepDownTheTeamIsSmaller(World world) {
        Cell bob = cell(world, " WHERE [Employee].[Employee].[Ann].[Bob]");

        assertThat(bob.getValue()).isEqualTo(6.0);
        assertThat(bob.getDrillThroughCount()).isEqualTo(2);
    }

    /** At the bottom there is one fact, and nobody below. */
    @Test
    void atTheBottomThereIsOneFact(World world) {
        Cell cid = cell(world, " WHERE [Employee].[Employee].[Ann].[Bob].[Cid]");

        assertThat(cid.getValue()).isEqualTo(4.0);
        assertThat(cid.getDrillThroughCount()).isEqualTo(1);
    }

    /**
     * Two cells of the same value, one with a team and one without: Eve reads sixteen from her own fact, and
     * a count that followed the value rather than the facts could not tell them apart.
     */
    @Test
    void sameValueDoesNotMeanSameRows(World world) {
        Cell eve = cell(world, " WHERE [Employee].[Employee].[Eve]");
        Cell dan = cell(world, " WHERE [Employee].[Employee].[Ann].[Dan]");

        assertThat(eve.getDrillThroughCount()).isEqualTo(1);
        assertThat(dan.getDrillThroughCount()).isEqualTo(1);
        assertThat(cell(world, " WHERE [Employee].[Employee].[Ann].[Bob]").getDrillThroughCount()).isEqualTo(2);
    }

    /** Naming nobody reaches every fact there is. */
    @Test
    void namingNobodyReachesEveryFact(World world) {
        Cell all = cell(world, "");

        assertThat(all.getValue()).isEqualTo(31.0);
        assertThat(all.getDrillThroughCount()).isEqualTo(5);
    }
}
