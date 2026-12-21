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
package org.eclipse.daanse.olap.itests.provider.access;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * One role per person: the way this engine answers "each salesperson sees their own customers".
 *
 * <p>There is no notion of a user here -- a connection names roles, and the roles come from whatever
 * authenticated the caller. So the person is the role: a role {@code anna} that grants what Anna may see, a
 * role {@code bodo} for Bodo. Named together, as someone standing in for both would, the roles add up, which
 * is what a union of roles is for.
 *
 * <pre>
 * Geo              Amount    anna sees    bodo sees    both named
 * DE                 30        10           20           30
 *   Berlin           10        Berlin       --           Berlin
 *   Jena             20        --           Jena         Jena
 * </pre>
 */
class ARoleNamedAfterAPersonSeesThatPersonsRowsTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount"))
            .role("anna", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[DE].[Berlin]", Access.Member.ALL))))
            .role("bodo", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[DE].[Jena]", Access.Member.ALL))))
            .build();

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(SHOP, store -> store
            .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 10).add()
            .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add()));

    private static final String CITIES =
            "SELECT {[Measures].[Amount]} ON 0, [Geo].[DE].Children ON 1 FROM [Sales]";

    @Test
    void annaSeesHerCityAndNobodyElses(World world) {
        assertThatMdx(world.run(CITIES, "anna")).rows().hasNames("Berlin");
        assertThatMdx(world.run(CITIES, "anna")).cell("Berlin", "Amount").hasValue(10);
    }

    @Test
    void bodoSeesHis(World world) {
        assertThatMdx(world.run(CITIES, "bodo")).rows().hasNames("Jena");
        assertThatMdx(world.run(CITIES, "bodo")).cell("Jena", "Amount").hasValue(20);
    }

    /** Someone standing in for both is named for both, and sees both -- in either order. */
    @Test
    void namingBothRolesSeesBothCities(World world) {
        assertThatMdx(world.run(CITIES, "anna", "bodo")).rows().hasNames("Berlin", "Jena");
        assertThatMdx(world.run(CITIES, "bodo", "anna")).rows().hasNames("Berlin", "Jena");
    }

    /** What the country shows each of them: the one city they may see, rolled up over it. */
    @Test
    void theCountryShowsEachPersonWhatTheyMaySee(World world) {
        String country = "SELECT {[Measures].[Amount]} ON 0, {[Geo].[DE]} ON 1 FROM [Sales]";

        assertThatMdx(world.run(country, "anna")).cell("DE", "Amount").hasValue(10);
        assertThatMdx(world.run(country, "bodo")).cell("DE", "Amount").hasValue(20);
        assertThatMdx(world.run(country, "anna", "bodo")).cell("DE", "Amount").hasValue(30);
    }
}
