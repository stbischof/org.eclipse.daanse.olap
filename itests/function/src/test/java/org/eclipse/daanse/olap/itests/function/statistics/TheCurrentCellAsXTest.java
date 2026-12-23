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
package org.eclipse.daanse.olap.itests.function.statistics;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * With the X series left out, the current cell of each element is X: the same result as naming the
 * context measure. The function stands in a calculated member of the row hierarchy, so that the measure of
 * the column -- W, not proportional to X -- is the current one.
 *
 * <pre>
 * X = 10, 20, 30, 40, 50        W = 3, 1, 4, 1, 5
 * </pre>
 */
class TheCurrentCellAsXTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H"))).measure("X").measure("W"))
            .build(), store -> {
                int[] w = { 3, 1, 4, 1, 5 };
                for (int i = 0; i < 5; i++) {
                    store.fact("Sales").at("H", "v" + (i + 1)).value("X", 10 * (i + 1)).value("W", w[i]).add();
                }
            }));

    private static final String S = "[H].[H].[H].Members";

    private static double over(World world, String formula) {
        Connection c = world.connection();
        var result = c.execute(c.parseQuery("WITH MEMBER [H].[H].[Stat] AS '" + formula + "' SELECT {[Measures].[W]} ON 0, {[H].[H].[Stat]} ON 1 FROM [Sales]"));
        return ((Number) result.getCell(new int[] { 0, 0 }).getValue()).doubleValue();
    }

    /** Functions with the set, Y and an optional X. */
    @ParameterizedTest
    @ValueSource(strings = { "Correlation", "Covariance", "CovarianceN", "LinRegIntercept", "LinRegSlope", "LinRegR2", "LinRegVariance" })
    void withXLeftOutTheCurrentCellIsX(String function, World world) {
        double implicit = over(world, function + "(" + S + ", [Measures].[X])");
        double explicit = over(world, function + "(" + S + ", [Measures].[X], [Measures].[W])");

        assertThat(implicit).isEqualTo(explicit);
        assertThat(implicit).isNotEqualTo(over(world, function + "(" + S + ", [Measures].[X], [Measures].[X])"));
    }

    /** LinRegPoint with its fourth argument left out. */
    @Test
    void linRegPointWithTheFourthArgumentLeftOut(World world) {
        double implicit = over(world, "LinRegPoint(2, " + S + ", [Measures].[X])");
        double explicit = over(world, "LinRegPoint(2, " + S + ", [Measures].[X], [Measures].[W])");

        assertThat(implicit).isEqualTo(explicit);
    }
}
