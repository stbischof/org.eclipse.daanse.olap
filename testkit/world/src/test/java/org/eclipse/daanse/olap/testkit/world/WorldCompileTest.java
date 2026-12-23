/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.function.def.logical.IsEmptyCalc;
import org.eclipse.daanse.olap.function.def.logical.IsEmptyFunDef;
import org.eclipse.daanse.olap.metadata.Olap;
import org.junit.jupiter.api.Test;

/** A world compiles an expression against its cube without running a query, for checks on the shape. */
class WorldCompileTest {

    @Test
    void anExpressionIsBoundAndCompiledAgainstTheOnlyCube() {
        try (World world = Shop.world()) {
            world.compile("IsEmpty([Measures].[Amount])").resolvesTo(IsEmptyFunDef.class).isCalc(IsEmptyCalc.class)
                    .dependsOn("[Store].[Store]");
        }
    }

    @Test
    void theCompiledExpressionEvaluatesInTheDefaultContext() {
        try (World world = Shop.world()) {
            // two whole numbers add up to a whole number
            assertThat(world.compile("1 + 2").evaluate()).isEqualTo((short) 3);
        }
    }

    @Test
    void aCatalogOfSeveralCubesAsksForTheCube() {
        var twoCubes = Olap.catalog("Two")
                .cube("A", c -> c.dimension("D", d -> d.hierarchy(h -> h.level("L"))).measure("M"))
                .cube("B", c -> c.dimension("D", d -> d.hierarchy(h -> h.level("L"))).measure("M"))
                .build();
        try (World world = World.of(twoCubes)) {
            assertThatThrownBy(() -> world.compile("1")).hasMessageContaining("[A, B]")
                    .hasMessageContaining("compile(cube, mdx)");
            assertThat(world.compile("B", "1 + 1").evaluate()).isEqualTo((short) 2);
        }
    }
}
