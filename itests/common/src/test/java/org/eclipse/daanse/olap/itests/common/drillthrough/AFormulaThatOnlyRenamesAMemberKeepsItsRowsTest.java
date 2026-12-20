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

import java.util.ArrayList;
import java.util.List;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.DrillThroughRows;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A member of a hierarchy other than the measures whose formula does no more than name one stored member
 * stands for that member's facts.
 *
 * <pre>
 * Geo        Amount   facts
 * All          31     5
 * ├─ A          7     3      JustA = [Geo].[A]
 * │                          AlsoA = Aggregate({[Geo].[A]})
 * └─ B         24     2      BothOfThem = Aggregate({[Geo].[A], [Geo].[B]})
 * </pre>
 *
 * Two formulas rename without changing what stands behind them: the member itself, and a total over a set
 * of one. A cell at such a member therefore reaches three rows, not five -- a formula that is dropped
 * instead of followed would restrict nothing and show every fact. A total over a set of two is a different
 * matter: it is no rename, and a coordinate worked out by a formula that does more than rename names no
 * rows at all -- the engine this comes from answers the same way.
 */
class AFormulaThatOnlyRenamesAMemberKeepsItsRowsTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .measure("Amount")
                    .calculatedMember("JustA", "[Geo].[Geo].[A]", m -> m.hierarchy("[Geo].[Geo]"))
                    .calculatedMember("AlsoA", "Aggregate({[Geo].[Geo].[A]})", m -> m.hierarchy("[Geo].[Geo]"))
                    .calculatedMember("BothOfThem", "Aggregate({[Geo].[Geo].[A], [Geo].[Geo].[B]})",
                            m -> m.hierarchy("[Geo].[Geo]")))
            .build(), store -> store
                    .fact("Sales").at("Geo", "A").value("Amount", 1).add()
                    .fact("Sales").at("Geo", "A").value("Amount", 2).add()
                    .fact("Sales").at("Geo", "A").value("Amount", 4).add()
                    .fact("Sales").at("Geo", "B").value("Amount", 8).add()
                    .fact("Sales").at("Geo", "B").value("Amount", 16).add()));

    private static Cell cell(World world, String mdx) {
        Connection connection = world.connection();
        return connection.execute(connection.parseQuery(mdx)).getCell(new int[] { 0 });
    }

    private static Cell at(World world, String member) {
        return cell(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE " + member);
    }

    /** The stored member itself, so the numbers the formulas have to match are pinned. */
    @Test
    void theStoredMemberHasItsOwnFacts(World world) {
        Cell a = at(world, "[Geo].[Geo].[A]");

        assertThat(a.getValue()).isEqualTo(7.0);
        assertThat(a.getDrillThroughCount()).isEqualTo(3);
    }

    /** A formula that is nothing but the member stands for the same facts. */
    @Test
    void aFormulaThatIsTheMemberStandsForItsFacts(World world) {
        Cell justA = at(world, "[Geo].[Geo].[JustA]");

        assertThat(justA.getValue()).isEqualTo(7.0);
        assertThat(justA.canDrillThrough()).isTrue();
        assertThat(justA.getDrillThroughCount()).isEqualTo(3);
    }

    /** A total over a set of one names that one, so it stands for its facts too. */
    @Test
    void aTotalOverASetOfOneStandsForThatOne(World world) {
        Cell alsoA = at(world, "[Geo].[Geo].[AlsoA]");

        assertThat(alsoA.getValue()).isEqualTo(7.0);
        assertThat(alsoA.canDrillThrough()).isTrue();
        assertThat(alsoA.getDrillThroughCount()).isEqualTo(3);
    }

    /**
     * A total over two members is no rename: it names no single member, so there is nothing to put in the
     * coordinate and the cell names no rows. Its value is still the total of both.
     */
    @Test
    void aTotalOverTwoMembersNamesNoRows(World world) {
        Cell both = at(world, "[Geo].[Geo].[BothOfThem]");

        assertThat(both.getValue()).isEqualTo(31.0);
        assertThat(both.canDrillThrough()).isFalse();
        assertThat(both.getDrillThroughCount()).isEqualTo(-1);
    }

    /** The rows of the renaming formula are the rows of the member, not merely as many. */
    @Test
    void itsRowsAreTheMembersRows(World world) {
        assertThat(rowsOf(at(world, "[Geo].[Geo].[JustA]")))
                .isEqualTo(rowsOf(at(world, "[Geo].[Geo].[A]")));
    }

    private static List<String> rowsOf(Cell cell) {
        List<String> rows = new ArrayList<>();
        try (DrillThroughRows facts =
                cell.drillThroughInternal(0, 0, List.of(), false, null)) {
            while (facts.next()) {
                rows.add(String.valueOf(facts.getValue(0)) + "=" + facts.getValue(1));
            }
        }
        return rows;
    }
}
