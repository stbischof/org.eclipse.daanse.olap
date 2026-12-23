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
package org.eclipse.daanse.olap.itests.function.time;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A time dimension with two hierarchies that both have a year level, the SSAS rule: Ytd of a member
 * of the second hierarchy, and Ytd() in the context of such a member, give the periods of that hierarchy
 * up to the member -- not silently nothing because the period level was taken from the first hierarchy.
 *
 * <pre>
 * Time.Weeks: All > 2025 > W1..W4        Time.Quarters: 2025 > Q1..Q4        X = 1, 2, 4, 8 per week, per quarter
 * </pre>
 */
class YtdInASecondTimeHierarchyTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Time", d -> d.time()
                            .hierarchy("Weeks", h -> h.allMember("All Weeks").level("Year", l -> l.kind(LevelKind.TIME_YEARS)).level("Week", l -> l.kind(LevelKind.TIME_WEEKS)))
                            .hierarchy("Quarters", h -> h.noAllMember().level("Year", l -> l.kind(LevelKind.TIME_YEARS)).level("Quarter", l -> l.kind(LevelKind.TIME_QUARTERS))))
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                    .measure("X"))
            .build(), store -> {
                for (int i = 1; i <= 4; i++) {
                    store.fact("Sales").at("Time", 2025, "W" + i).atHierarchy("Time", "Quarters", 2025, "Q" + i).at("H", "h").value("X", 1 << (i - 1)).add();
                }
            }));

    private static final String Q = "[Time].[Quarters]";

    /** Ytd of a member of the second hierarchy: its periods up to the member. */
    @Test
    void ytdOfAMemberOfTheSecondHierarchy(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Ytd(" + Q + ".[2025].[Q3]) ON 1 FROM [Sales]")).rows().hasNames("Q1", "Q2", "Q3");
    }

    /** Ytd() in the context of a member of the second hierarchy, through Generate. */
    @Test
    void ytdWithoutAnArgumentInThatContext(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Generate({" + Q + ".[2025].[Q3]}, {Ytd()}) ON 1 FROM [Sales]")).rows().hasNames("Q1", "Q2", "Q3");
        assertThatMdx(world.run("WITH MEMBER [Measures].[Running] AS 'Sum(Ytd(), [Measures].[X])' SELECT {[Measures].[Running]} ON 0, " + Q + ".[Quarter].Members ON 1 FROM [Sales]"))
                .cell(on("Time", "Q3"), on("Measures", "Running")).hasValue(7);
    }

    /** The first hierarchy is still the one taken when nothing of the second is in the context. */
    @Test
    void theFirstHierarchyOtherwise(World world) {
        assertThatMdx(world.run("WITH MEMBER [Measures].[Running] AS 'Sum(Ytd(), [Measures].[X])' SELECT {[Measures].[Running]} ON 0, [Time].[Weeks].[Week].Members ON 1 FROM [Sales]"))
                .cell(on("Time", "W3"), on("Measures", "Running")).hasValue(7);
    }
}
