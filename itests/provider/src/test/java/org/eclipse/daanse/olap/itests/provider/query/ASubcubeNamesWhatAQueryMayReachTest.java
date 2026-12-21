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
package org.eclipse.daanse.olap.itests.provider.query;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A subcube names the members a query may reach, and it does so for every kind of catalog.
 *
 * <p>The whole of it lives in the shared engine: the query holds a subcube, resolving it leaves a set
 * expression per hierarchy, and the result works out which members of each hierarchy the query may name.
 * Nothing on that path asks what a catalog is made of, so a catalog built in code has it too.
 *
 * <pre>
 * Geo              Amount
 * ├─ DE              30
 * │   ├─ Berlin      10
 * │   └─ Jena        20
 * └─ FR               5
 *     └─ Paris         5
 * </pre>
 */
class ASubcubeNamesWhatAQueryMayReachTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount"))
            .role("PartOfDe", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[DE]", Access.Member.ALL)
                            .member("[Geo].[DE].[Jena]", Access.Member.NONE))))
            .build(), store -> store
                    .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "FR", "Paris").value("Amount", 5).add()));

    @Test
    void whatTheSubcubeLeavesOutIsNotOnTheAxis(World world) {
        QueryOutcome run = world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Country].Members ON 1 "
                + "FROM (SELECT {[Geo].[DE]} ON 0 FROM [Sales])");

        assertThatMdx(run).rows().hasNames("DE");
    }

    @Test
    void whatTheSubcubeNamesKeepsItsValue(World world) {
        QueryOutcome run = world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Country].Members ON 1 "
                + "FROM (SELECT {[Geo].[DE]} ON 0 FROM [Sales])");

        assertThatMdx(run).cell("DE", "Amount").hasValue(30);
    }

    /** Children of a member the subcube names: the subcube says which countries, not which cities. */
    @Test
    void theCitiesOfANamedCountryAreAllThere(World world) {
        QueryOutcome run = world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[DE].Children ON 1 "
                + "FROM (SELECT {[Geo].[DE]} ON 0 FROM [Sales])");

        assertThatMdx(run).rows().hasNames("Berlin", "Jena");
    }

    /** Without a subcube, the same query reaches both countries -- so the subcube is what differs. */
    @Test
    void withoutASubcubeBothCountriesAreOnTheAxis(World world) {
        QueryOutcome run = world.run(
                "SELECT {[Measures].[Amount]} ON 0, [Geo].[Country].Members ON 1 FROM [Sales]");

        assertThatMdx(run).rows().hasNames("DE", "FR");
    }

    /**
     * Where a subcube meets a role, asked at a level: empty on this art. The members of the subcube are right
     * (Exists under the role yields All, DE and Berlin) and the children of a named country are right (the
     * case below), but the level's members come back empty.
     */
    @Test
    void aSubcubeAskedByARoleShowsWhatTheRoleMaySee(World world) {
        QueryOutcome run = world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Country].Members ON 1 "
                + "FROM (SELECT {[Geo].[DE]} ON 0 FROM [Sales])", "PartOfDe");

        assertThatMdx(run).rows().hasNames("DE");
        assertThatMdx(run).cell("DE", "Amount").hasValue(10);
    }

    /** And the children of it, through the subcube, are the ones the role may see. */
    @Test
    void theCitiesARoleMaySeeThroughASubcube(World world) {
        QueryOutcome run = world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[DE].Children ON 1 "
                + "FROM (SELECT {[Geo].[DE]} ON 0 FROM [Sales])", "PartOfDe");

        assertThatMdx(run).rows().hasNames("Berlin");
    }
}
