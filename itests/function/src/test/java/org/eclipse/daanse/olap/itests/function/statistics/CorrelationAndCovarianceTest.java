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
 * Correlation is Pearson's coefficient over the pairs of a set; Covariance divides the sum of the products
 * of deviations by n, CovarianceN by n - 1; both are symmetric.
 *
 * <pre>
 * X = 10, 20, 30, 40, 50        Y = X*X: Sxx 1000, Syy 3 740 000, Sxy 60 000
 * </pre>
 */
class CorrelationAndCovarianceTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H"))).measure("X"))
            .build(), store -> {
                int x = 10;
                for (String v : new String[] { "v1", "v2", "v3", "v4", "v5" }) {
                    store.fact("Sales").at("H", v).value("X", x).add();
                    x += 10;
                }
            }));

    private static final String S = "[H].[H].[H].Members";
    private static final String X = "[Measures].[X]";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    /** Y = X*X: just under one; equal series: exactly one; opposite series: exactly minus one. */
    @Test
    void pearsonsCoefficient(World world) {
        assertThatMdx(world.run(asked("Correlation(" + S + ", " + X + " * " + X + ", " + X + ")"))).cell(on("Measures", "Asked"))
                .hasNumberCloseTo(60000.0 / Math.sqrt(1000.0 * 3740000.0), 1e-9);
        assertThatMdx(world.run(asked("Correlation(" + S + ", " + X + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(1, 1e-12);
        assertThatMdx(world.run(asked("Correlation(" + S + ", -" + X + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(-1, 1e-12);
    }

    /** A constant series has no variance: NaN, no exception. */
    @Test
    void aConstantSeriesGivesNaN(World world) {
        assertThatMdx(world.run(asked("Correlation(" + S + ", 7, " + X + ")"))).cell(on("Measures", "Asked")).hasValue(Double.NaN);
    }

    /** Covariance divides by n, CovarianceN by n - 1. */
    @Test
    void covarianceByNAndCovarianceNByNMinusOne(World world) {
        assertThatMdx(world.run(asked("Covariance(" + S + ", " + X + " * " + X + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(12000, 1e-9);
        assertThatMdx(world.run(asked("CovarianceN(" + S + ", " + X + " * " + X + ", " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(15000, 1e-9);
    }

    /** Both are symmetric in X and Y. */
    @Test
    void bothAreSymmetric(World world) {
        assertThatMdx(world.run(asked("Covariance(" + S + ", " + X + ", " + X + " * " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(12000, 1e-9);
        assertThatMdx(world.run(asked("CovarianceN(" + S + ", " + X + ", " + X + " * " + X + ")"))).cell(on("Measures", "Asked")).hasNumberCloseTo(15000, 1e-9);
    }

    /** CovarianceN over exactly one pair divides by nought: NaN, no exception. */
    @Test
    void covarianceNOverOnePairGivesNaN(World world) {
        assertThatMdx(world.run(asked("CovarianceN({[H].[H].[v3]}, " + X + " * " + X + ", " + X + ")"))).cell(on("Measures", "Asked")).hasValue(Double.NaN);
    }
}
