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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A pair with an empty value falls out; over an empty set, or a set whose pairs are all empty, every
 * function gives an empty cell.
 *
 * <pre>
 * X = 10, 20, 30, 40, 50        Y2 only at v1 = 10 and v3 = 30: two pairs (10, 10) and (30, 30)
 * </pre>
 */
class PairsWithEmptyValuesTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H"))).measure("X").measure("Y2"))
            .build(), store -> store
                    .fact("Sales").at("H", "v1").value("X", 10).value("Y2", 10).add()
                    .fact("Sales").at("H", "v2").value("X", 20).add()
                    .fact("Sales").at("H", "v3").value("X", 30).value("Y2", 30).add()
                    .fact("Sales").at("H", "v4").value("X", 40).add()
                    .fact("Sales").at("H", "v5").value("X", 50).add()));

    private static final String ALL = "[H].[H].[H].Members";
    private static final String NONE = "{}";
    private static final String EMPTY_PAIRS = "{[H].[H].[v2], [H].[H].[v4]}";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    /** Only the two complete pairs count. */
    @Test
    void onlyTheCompletePairsCount(World world) {
        assertThatMdx(world.run(asked("Covariance(" + ALL + ", [Measures].[Y2], [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(100, 1e-9);
        assertThatMdx(world.run(asked("CovarianceN(" + ALL + ", [Measures].[Y2], [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(200, 1e-9);
        assertThatMdx(world.run(asked("Correlation(" + ALL + ", [Measures].[Y2], [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(1, 1e-12);
        assertThatMdx(world.run(asked("LinRegSlope(" + ALL + ", [Measures].[Y2], [Measures].[X])"))).cell(on("Measures", "Asked")).hasNumberCloseTo(1, 1e-12);
    }

    /** Over an empty set, every function gives an empty cell. */
    @ParameterizedTest
    @ValueSource(strings = { "Correlation", "Covariance", "CovarianceN", "LinRegSlope", "LinRegIntercept", "LinRegR2", "LinRegVariance" })
    void overAnEmptySetAnEmptyCell(String function, World world) {
        assertThatMdx(world.run(asked(function + "(" + NONE + ", [Measures].[Y2], [Measures].[X])"))).cell(on("Measures", "Asked")).isEmpty();
    }

    /** Over a set whose pairs are all empty, every function gives an empty cell. */
    @ParameterizedTest
    @ValueSource(strings = { "Correlation", "Covariance", "CovarianceN", "LinRegSlope", "LinRegIntercept", "LinRegR2", "LinRegVariance" })
    void overOnlyEmptyPairsAnEmptyCell(String function, World world) {
        assertThatMdx(world.run(asked(function + "(" + EMPTY_PAIRS + ", [Measures].[Y2], [Measures].[X])"))).cell(on("Measures", "Asked")).isEmpty();
    }

    /** LinRegPoint likewise. */
    @Test
    void linRegPointLikewise(World world) {
        assertThatMdx(world.run(asked("LinRegPoint(5, " + NONE + ", [Measures].[Y2], [Measures].[X])"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("LinRegPoint(5, " + EMPTY_PAIRS + ", [Measures].[Y2], [Measures].[X])"))).cell(on("Measures", "Asked")).isEmpty();
    }
}
