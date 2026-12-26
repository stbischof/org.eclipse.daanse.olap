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
package org.eclipse.daanse.olap.itests.provider.access.rollup;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * A calculated member reckons on what the role sees, so a formula over a partly locked parent works on the
 * partial sum whatever its solve order says.
 *
 * <pre>
 * Geo              Amount
 * All Geo            30
 * └─ DE              30     granted
 *    ├─ Berlin       10
 *    └─ Jena         20     locked away
 * </pre>
 */
class CalculatedMemberOverARolledUpMemberTest {

    static String twiceTheCountryWithSolveOrder(int solveOrder) {
        return "WITH MEMBER [Measures].[Twice] AS '[Measures].[Amount] * 2', SOLVE_ORDER = " + solveOrder
                + " SELECT {[Measures].[Amount], [Measures].[Twice]} ON 0, {[Geo].[DE]} ON 1 FROM [Sales]";
    }

    static void seesGermanyWithoutJena(RoleBuilder role, Access.Rollup rollup) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                .rollup(rollup)
                .member("[Geo].[DE]", Access.Member.ALL)
                .member("[Geo].[DE].[Jena]", Access.Member.NONE)));
    }

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount"))
            .role("Partial", r -> seesGermanyWithoutJena(r, Access.Rollup.PARTIAL))
            .role("Hidden", r -> seesGermanyWithoutJena(r, Access.Rollup.HIDDEN))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add());
    }

    @Nested
    class WhenAFormulaReckonsOnAPartlyLockedParent {

        @Test
        void thePartialSumGoesIntoTheFormulaWhateverTheSolveOrder() {
            try (World world = shop()) {
                for (int solveOrder : new int[] { 0, 10 }) {
                    QueryOutcome run = world.run(twiceTheCountryWithSolveOrder(solveOrder), "Partial");

                    assertThatMdx(run).cell(on("Geo", "DE"), on("Measures", "Amount")).hasValue(10);
                    assertThatMdx(run).cell(on("Geo", "DE"), on("Measures", "Twice")).hasValue(20);
                }
            }
        }

        @Test
        void aFormulaOverAParentThatShowsNothingShowsNothingItself() {
            try (World world = shop()) {
                QueryOutcome run = world.run(twiceTheCountryWithSolveOrder(0), "Hidden");

                assertThatMdx(run).cell(on("Geo", "DE"), on("Measures", "Amount")).isEmpty();
                assertThatMdx(run).cell(on("Geo", "DE"), on("Measures", "Twice")).isEmpty();
            }
        }
    }
}
