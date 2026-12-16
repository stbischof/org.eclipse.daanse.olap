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
package org.eclipse.daanse.olap.itests.function.visualtotals;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * A visual total stands for the member it wraps, from either side: Intersect keeps the members of the drill-down that
 * the visual totals name, whichever set comes first, as Excel asks it.
 *
 * <pre>
 * USA  CA  Los Angeles 10, San Francisco 20
 *      OR  Salem       40
 * </pre>
 */
class AVisualTotalIsItsMemberBothWaysTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo")
                    .level("Country").level("State").level("City")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "USA", "CA", "Los Angeles").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "USA", "CA", "San Francisco").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "USA", "OR", "Salem").value("Amount", 40).add());

    private static final String TOTALS = "VisualTotals(Distinct(Hierarchize({Ascendants([Geo].[Geo].[USA].[CA]),"
            + " Descendants([Geo].[Geo].[USA].[CA])})))";

    private static final String DRILLED = "{DrilldownLevel({[Geo].[Geo].[All Geo]})}";

    @AfterAll
    static void close() {
        SHOP.close();
    }

    private static List<String> rows(String set) {
        return SHOP.run("SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]").view().orElseThrow()
                .axis(1).orElseThrow().uniqueNames();
    }

    @Test
    void theDrillDownIntersectedWithTheTotals() {
        assertThat(rows("Hierarchize(Intersect(" + DRILLED + ", " + TOTALS + "))"))
                .containsExactly("[Geo].[Geo].[All Geo]", "[Geo].[Geo].[USA]");
    }

    @Test
    void theTotalsIntersectedWithTheDrillDown() {
        assertThat(rows("Hierarchize(Intersect(" + TOTALS + ", " + DRILLED + "))"))
                .containsExactly("[Geo].[Geo].[All Geo]", "[Geo].[Geo].[USA]");
    }
}
