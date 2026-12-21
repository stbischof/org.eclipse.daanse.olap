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
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A slicer holding a set, a role that hides one city, and an expression naming a member of the same hierarchy.
 *
 * <p>A set in the slicer stands for the sum over its members, and a member named in an expression stands for
 * itself. Where the named member is an ancestor of the set's members, the named one decides -- the set does not
 * narrow it -- and under a role that member is what the role may see of it.
 *
 * <pre>
 * Geo              Amount    the role sees        the slicer holds
 * DE                 42        22                   15
 *   Berlin           10        10                   Berlin
 *   Kiel              5         5                   Kiel
 *   Hamburg           7         7                   --
 *   Jena             20        -- locked away       --
 * </pre>
 */
class ASetSlicerMeetsAnAncestorNamedInAnExpressionTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount"))
            .role("Partial", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[DE]", Access.Member.ALL)
                            .member("[Geo].[DE].[Jena]", Access.Member.NONE))))
            .build();

    private static final String SLICER = " FROM [Sales] WHERE {[Geo].[DE].[Berlin], [Geo].[DE].[Kiel]}";

    private static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Kiel").value("Amount", 5).add()
                .fact("Sales").at("Geo", "DE", "Hamburg").value("Amount", 7).add()
                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add());
    }

    /** The slicer alone: the two cities it holds, and the locked one is not among them anyway. */
    @Test
    void theSetInTheSlicerSumsTheCitiesItHolds() {
        try (World world = shop()) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0" + SLICER, "Partial"))
                    .cell(on("Measures", "Amount")).hasValue(15);
        }
    }

    /** The country named in an expression: what the role may see of it, not what the slicer holds. */
    @Test
    void theCountryNamedInAnExpressionIsWhatTheRoleMaySeeOfIt() {
        try (World world = shop()) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[DeAmount] AS '([Measures].[Amount], [Geo].[DE])' "
                    + "SELECT {[Measures].[DeAmount]} ON 0" + SLICER, "Partial"))
                    .cell(on("Measures", "DeAmount")).hasValue(22);
        }
    }

    /** Without the role the same expression reads the whole country, locked city and all. */
    @Test
    void withoutTheRoleItIsTheWholeCountry() {
        try (World world = shop()) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[DeAmount] AS '([Measures].[Amount], [Geo].[DE])' "
                    + "SELECT {[Measures].[DeAmount]} ON 0" + SLICER))
                    .cell(on("Measures", "DeAmount")).hasValue(42);
        }
    }

    /** A city of the set named in an expression stands for itself, not for the set. */
    @Test
    void aCityOfTheSetNamedInAnExpressionStandsForItself() {
        try (World world = shop()) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[BerlinAmount] AS '([Measures].[Amount], "
                    + "[Geo].[DE].[Berlin])' SELECT {[Measures].[BerlinAmount]} ON 0" + SLICER, "Partial"))
                    .cell(on("Measures", "BerlinAmount")).hasValue(10);
        }
    }
}
