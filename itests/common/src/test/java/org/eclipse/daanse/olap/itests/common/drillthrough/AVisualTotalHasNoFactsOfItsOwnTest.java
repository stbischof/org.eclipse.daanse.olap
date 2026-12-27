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
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A member that shows a total over part of what lies under it has no facts of its own.
 *
 * <pre>
 * Geo        Amount   over {A, A1}   over {A, A1, A2}
 * A            7      shows 1        shows 3
 * ├─ A1        1
 * ├─ A2        2
 * └─ A3        4
 * B            8
 * </pre>
 *
 * The total is worked out over the members kept, so the member standing at A is no longer the country. How
 * far that goes depends on how many were kept, and the two cases differ:
 *
 * <ul>
 * <li>Kept one, and the total is only another name for that one. It stands for the same facts, and its rows
 * are that member's rows.
 * <li>Kept two, and the total stands for a sum of its own that no single member names. No set of facts
 * answers for it.
 * </ul>
 *
 * An ordinary member on the same axis is untouched either way and shows its own facts.
 */
class AVisualTotalHasNoFactsOfItsOwnTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "A", "A1").value("Amount", 1).add()
                    .fact("Sales").at("Geo", "A", "A2").value("Amount", 2).add()
                    .fact("Sales").at("Geo", "A", "A3").value("Amount", 4).add()
                    .fact("Sales").at("Geo", "B", "B1").value("Amount", 8).add()));

    private static final String KEPT_ONE = "SELECT {[Measures].[Amount]} ON 0, "
            + "VisualTotals({[Geo].[Geo].[A], [Geo].[Geo].[A].[A1]}) ON 1 FROM [Sales]";

    private static final String KEPT_TWO = "SELECT {[Measures].[Amount]} ON 0, "
            + "VisualTotals({[Geo].[Geo].[A], [Geo].[Geo].[A].[A1], [Geo].[Geo].[A].[A2]}) ON 1 FROM [Sales]";

    private static Result run(World world, String mdx) {
        Connection connection = world.connection();
        return connection.execute(connection.parseQuery(mdx));
    }

    /** The total shows the share of what was kept, and the two shares differ. */
    @Test
    void theTotalShowsTheShareOfWhatWasKept(World world) {
        assertThat(run(world, KEPT_ONE).getCell(new int[] { 0, 0 }).getValue()).isEqualTo(1.0);
        assertThat(run(world, KEPT_TWO).getCell(new int[] { 0, 0 }).getValue()).isEqualTo(3.0);
    }

    /**
     * Kept one, and the total is only another name for it: it stands for that member's facts, which is the
     * one fact behind A1.
     */
    @Test
    void keptOneTheTotalStandsForThatOnesFacts(World world) {
        Cell total = run(world, KEPT_ONE).getCell(new int[] { 0, 0 });

        assertThat(total.canDrillThrough()).isTrue();
        assertThat(total.getDrillThroughCount()).isEqualTo(1);
    }

    /** Kept two, and no single member names the sum, so no set of facts answers for it. */
    @Test
    void keptTwoNoFactsAnswerForTheTotal(World world) {
        Cell total = run(world, KEPT_TWO).getCell(new int[] { 0, 0 });

        assertThat(total.canDrillThrough()).isFalse();
        assertThat(total.getDrillThroughCount()).isEqualTo(-1);
    }

    /** The ordinary member beside it is untouched and shows its own facts. */
    @Test
    void theOrdinaryMemberBesideItShowsItsOwnFacts(World world) {
        Cell city = run(world, KEPT_TWO).getCell(new int[] { 0, 1 });

        assertThat(city.getValue()).isEqualTo(1.0);
        assertThat(city.canDrillThrough()).isTrue();
        assertThat(city.getDrillThroughCount()).isEqualTo(1);
    }

    /** Without any total, the same country has its three facts, so the total is what differs. */
    @Test
    void withoutTheTotalTheCountryHasItsFacts(World world) {
        Cell country = run(world, "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[A]} ON 1 FROM [Sales]")
                .getCell(new int[] { 0, 0 });

        assertThat(country.getValue()).isEqualTo(7.0);
        assertThat(country.getDrillThroughCount()).isEqualTo(3);
    }
}
