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
package org.eclipse.daanse.olap.itests.provider.query;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A subcube that names members of two hierarchies restricts both of them.
 *
 * <p>The set a subcube leaves per hierarchy is worked out one hierarchy at a time, and a hierarchy is only
 * served by the subcube axes that mention it. With a subcube over two axes, each hierarchy has to pick up
 * its own restriction and ignore the other's -- neither losing one, nor letting one axis speak for both.
 *
 * <pre>
 * Geo \ Time    2023   2024
 * DE              1      2
 * FR              4      8
 * </pre>
 *
 * The values are powers of two, so any wrong combination of the two restrictions reads as a different sum
 * and cannot pass by accident.
 */
class ASubcubeOverTwoHierarchiesRestrictsBothTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country")))
                    .dimension("Time", d -> d.hierarchy(h -> h.level("Year")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "DE").at("Time", "2023").value("Amount", 1).add()
                    .fact("Sales").at("Geo", "DE").at("Time", "2024").value("Amount", 2).add()
                    .fact("Sales").at("Geo", "FR").at("Time", "2023").value("Amount", 4).add()
                    .fact("Sales").at("Geo", "FR").at("Time", "2024").value("Amount", 8).add()));

    private static final String TWO_AXES =
            " FROM (SELECT {[Geo].[DE]} ON 0, {[Time].[2024]} ON 1 FROM [Sales])";

    /** The first hierarchy of the subcube: only the country it names is on the axis. */
    @Test
    void theCountryAxisHoldsOnlyWhatTheSubcubeNames(World world) {
        QueryOutcome run = world.run(
                "SELECT {[Measures].[Amount]} ON 0, [Geo].[Country].Members ON 1" + TWO_AXES);

        assertThatMdx(run).rows().hasNames("DE");
    }

    /** The second hierarchy of the subcube: it is restricted too, not left whole. */
    @Test
    void theYearAxisHoldsOnlyWhatTheSubcubeNames(World world) {
        QueryOutcome run = world.run(
                "SELECT {[Measures].[Amount]} ON 0, [Time].[Year].Members ON 1" + TWO_AXES);

        assertThatMdx(run).rows().hasNames("2024");
    }

    /** Both restrictions at once: the one cell they leave, and its own value. */
    @Test
    void theCellTheTwoRestrictionsLeaveIsTheirCrossing(World world) {
        QueryOutcome run = world.run("SELECT {[Measures].[Amount]} ON 0, "
                + "[Geo].[Country].Members ON 1, [Time].[Year].Members ON 2" + TWO_AXES);

        assertThatMdx(run).cell(on("Geo", "DE"), on("Time", "2024"), on("Measures", "Amount")).hasValue(2);
    }

    /**
     * The country named in the subcube, with the year hierarchy left off the axes: its total over the years is
     * the total over what the subcube keeps, 2024 alone -- the visual total SSAS shows in a subselect; only
     * {@code NON VISUAL} would keep the real total (3 before).
     */
    @Test
    void theCountryReadsAsTheTotalOfTheYearTheSubcubeKeeps(World world) {
        QueryOutcome run = world.run(
                "SELECT {[Measures].[Amount]} ON 0, {[Geo].[DE]} ON 1" + TWO_AXES);

        assertThatMdx(run).cell("DE", "Amount").hasValue(2);
    }

    /** Without a subcube the same questions reach everything, so the subcube is what differs. */
    @Test
    void withoutASubcubeEverythingIsReachable(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Country].Members ON 1 FROM [Sales]"))
                .rows().hasNames("DE", "FR");
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Time].[Year].Members ON 1 FROM [Sales]"))
                .rows().hasNames("2023", "2024");
    }

    /** A subcube over one of the two hierarchies leaves the other whole. */
    @Test
    void aSubcubeOverOneHierarchyLeavesTheOtherWhole(World world) {
        String oneAxis = " FROM (SELECT {[Geo].[DE]} ON 0 FROM [Sales])";

        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Country].Members ON 1" + oneAxis))
                .rows().hasNames("DE");
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Time].[Year].Members ON 1" + oneAxis))
                .rows().hasNames("2023", "2024");
    }
}
