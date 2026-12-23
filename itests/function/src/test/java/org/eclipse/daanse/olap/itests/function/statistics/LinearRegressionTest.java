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

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The least-squares line over pairs (X, Y): slope and intercept, the point at an x, the coefficient of
 * determination and the variance of the residuals.
 *
 * <pre>
 * X = 10, 20, 30, 40, 50
 * Y = X*X:     slope 60, intercept -700, point at 35: 1400, R2 = 3 600 000 / 3 740 000
 * Y = 2X + 5:  slope 2, intercept 5, R2 = 1, residual variance 0
 * Time: Q1..Q4 with 1, 4, 9, 16; the position as X: slope 5, so neighbours differ by 5
 * </pre>
 */
class LinearRegressionTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Quarter")))
                    .measure("X"))
            .build(), store -> {
                int[] q = { 1, 4, 9, 16 };
                for (int i = 0; i < 5; i++) {
                    store.fact("Sales").at("H", "v" + (i + 1)).at("Time", "Q1").value("X", 10 * (i + 1)).add();
                }
                for (int i = 0; i < 4; i++) {
                    store.fact("Sales").at("H", "t").at("Time", "Q" + (i + 1)).value("X", q[i]).add();
                }
            }));

    private static final String S = "Except([H].[H].[H].Members, {[H].[H].[t]})";
    private static final String X = "[Measures].[X]";
    private static final String SQUARE = X + " * " + X;
    private static final String LINE = "2 * " + X + " + 5";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales] WHERE [Time].[Time].[Q1]";
    }

    /** Slope and intercept for Y = X*X and for Y = 2X + 5. */
    @Test
    void slopeAndIntercept(World world) {
        assertThatMdx(world.run(asked("LinRegSlope(" + S + ", " + SQUARE + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(60, 1e-9);
        assertThatMdx(world.run(asked("LinRegIntercept(" + S + ", " + SQUARE + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(-700, 1e-9);
        assertThatMdx(world.run(asked("LinRegSlope(" + S + ", " + LINE + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(2, 1e-9);
        assertThatMdx(world.run(asked("LinRegIntercept(" + S + ", " + LINE + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(5, 1e-9);
    }

    /** A constant Y: slope nought, the constant as the intercept; a constant X: slope nought, the mean of Y. */
    @Test
    void aConstantSeries(World world) {
        assertThatMdx(world.run(asked("LinRegSlope(" + S + ", 7, " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(0, 1e-9);
        assertThatMdx(world.run(asked("LinRegIntercept(" + S + ", 7, " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(7, 1e-9);
        assertThatMdx(world.run(asked("LinRegSlope(" + S + ", " + SQUARE + ", 7)"))).cell(on("Measures", "Asked")).hasNumberCloseTo(0, 1e-9);
        assertThatMdx(world.run(asked("LinRegIntercept(" + S + ", " + SQUARE + ", 7)"))).cell(on("Measures", "Asked")).hasNumberCloseTo(1100, 1e-9);
    }

    /** The point at an x: slope times x plus intercept; a constant Y at every x; an empty x or set is empty. */
    @Test
    void thePointAtAnX(World world) {
        assertThatMdx(world.run(asked("LinRegPoint(35, " + S + ", " + SQUARE + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(1400, 1e-9);
        assertThatMdx(world.run(asked("LinRegPoint(35, " + S + ", 7, " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(7, 1e-9);
        assertThatMdx(world.run(asked("LinRegPoint(NULL, " + S + ", " + SQUARE + ", " + X + ")"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("LinRegPoint(35, {}, " + SQUARE + ", " + X + ")"))).cell(on("Measures", "Asked")).isEmpty();
    }

    /** The x point is worked out in the cell's context, X per element in the element's. */
    @Test
    void theXPointInTheCellsContext(World world) {
        String mdx = "WITH MEMBER [Measures].[AtX] AS 'LinRegPoint(" + X + ", " + S + ", " + SQUARE + ", " + X + ")' "
                + "SELECT {[Measures].[AtX]} ON 0, {[H].[H].[v3], [H].[H].[v5]} ON 1 FROM [Sales] WHERE [Time].[Time].[Q1]";

        assertThatMdx(world.run(mdx)).cell(on("H", "v3"), on("Measures", "AtX")).hasNumberCloseTo(1100, 1e-9);
        assertThatMdx(world.run(mdx)).cell(on("H", "v5"), on("Measures", "AtX")).hasNumberCloseTo(2300, 1e-9);
    }

    /** Over a run of periods with the position as X, neighbours lie the slope apart. */
    @Test
    void overPeriodsWithThePositionAsX(World world) {
        String mdx = "WITH SET Q AS '[Time].[Time].[Quarter].Members' "
                + "MEMBER [Measures].[Trend] AS 'LinRegPoint(Rank([Time].[Time].CurrentMember, Q), Q, " + X + ", Rank([Time].[Time].CurrentMember, Q))' "
                + "SELECT {[Measures].[Trend]} ON 0, Q ON 1 FROM [Sales] WHERE [H].[H].[t]";
        var result = world.run(mdx);

        assertThatMdx(result).cell(on("Time", "Q1"), on("Measures", "Trend")).hasNumberCloseTo(0, 1e-9);
        assertThatMdx(result).cell(on("Time", "Q2"), on("Measures", "Trend")).hasNumberCloseTo(5, 1e-9);
        assertThatMdx(result).cell(on("Time", "Q3"), on("Measures", "Trend")).hasNumberCloseTo(10, 1e-9);
        assertThatMdx(result).cell(on("Time", "Q4"), on("Measures", "Trend")).hasNumberCloseTo(15, 1e-9);
    }

    /** R2 lies between nought and one, the residual variance is not negative and nought for an exact line. */
    @Test
    void r2AndTheResidualVariance(World world) {
        assertThatMdx(world.run(asked("LinRegR2(" + S + ", " + SQUARE + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(3600000.0 / 3740000.0, 1e-9);
        assertThatMdx(world.run(asked("LinRegR2(" + S + ", " + LINE + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(1, 1e-9);
        assertThatMdx(world.run(asked("LinRegVariance(" + S + ", " + LINE + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(0, 1e-9);
        // the residuals of Y = X*X against the line: 140 000 in all, over n - 2 degrees of freedom
        assertThatMdx(world.run(asked("LinRegVariance(" + S + ", " + SQUARE + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(140000.0 / 3, 1e-6);
    }

    /** LinRegPoint at x agrees with LinRegSlope * x + LinRegIntercept of the same set. */
    @Test
    void thePointAgreesWithSlopeAndIntercept(World world) {
        assertThatMdx(world.run(asked("LinRegPoint(23, " + S + ", " + SQUARE + ", " + X + ") - (LinRegSlope(" + S + ", " + SQUARE + ", " + X
                + ") * 23 + LinRegIntercept(" + S + ", " + SQUARE + ", " + X + "))"))).cell(on("Measures", "Asked")).hasNumberCloseTo(0, 1e-9);
    }
}
