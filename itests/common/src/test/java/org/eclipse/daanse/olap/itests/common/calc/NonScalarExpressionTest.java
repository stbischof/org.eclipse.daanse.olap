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
package org.eclipse.daanse.olap.itests.common.calc;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A whole dimension or level where a single value belongs is refused when the query is read, not
 * carried into the evaluation and answered with whatever comes out.
 *
 * <pre>
 * Geo        Amount
 * └─ All       30
 *    ├─ Bay    10
 *    └─ Vale   20
 * </pre>
 */
class NonScalarExpressionTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.level("Spot"))).measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "Bay").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "Vale").value("Amount", 20).add()));

    private static QueryOutcome measuring(World world, String formula) {
        return world.run("WITH MEMBER [Measures].[Answer] AS '" + formula
                + "' SELECT {[Measures].[Answer]} ON 0 FROM [Sales]");
    }

    @Disabled("Expected: a whole dimension where a single value belongs is refused with a type error. "
            + "Today: the query runs and answers the cell with whatever the dimension turns into.")
    @Test
    void aDimensionWhereASingleValueBelongsIsRefused(World world) {
        assertThatMdx(measuring(world, "[Geo]")).failed();
    }

    @Test
    void aLevelWhereASingleValueBelongsIsRefused(World world) {
        assertThatMdx(measuring(world, "[Geo].[Geo].[Spot]")).failed();
    }

    /**
     * A number and a text compare by the order of their kinds, every number before every text, without converting
     * and without an error, as SSAS does.
     */
    @Test
    void aNumberComesBeforeEveryTextInAComparison(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, "
                + "Filter([Geo].[Geo].[Spot].Members, [Measures].[Amount] > \"abc\") ON 1 FROM [Sales]")).rows().isEmpty();
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, "
                + "Filter([Geo].[Geo].[Spot].Members, [Measures].[Amount] < \"abc\") ON 1 FROM [Sales]")).rows()
                .hasNames("Bay", "Vale");
        assertThatMdx(measuring(world, "5 > \"3\"")).cell("[Measures].[Answer]").hasValue(false);
        assertThatMdx(measuring(world, "5 < \"abc\"")).cell("[Measures].[Answer]").hasValue(true);
        assertThatMdx(measuring(world, "3 = \"3\"")).cell("[Measures].[Answer]").hasValue(false);
        assertThatMdx(measuring(world, "3 <> \"3\"")).cell("[Measures].[Answer]").hasValue(true);
        assertThatMdx(measuring(world, "\"a\" >= 1")).cell("[Measures].[Answer]").hasValue(true);
        assertThatMdx(measuring(world, "\"a\" <= 1")).cell("[Measures].[Answer]").hasValue(false);
    }

    @Test
    void aMemberWhereASingleValueBelongsIsTheValueOfThatMember(World world) {
        assertThatMdx(measuring(world, "[Geo].[Geo].[Bay]")).succeeded();
    }
}
