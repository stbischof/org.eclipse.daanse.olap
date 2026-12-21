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
package org.eclipse.daanse.olap.itests.function.nonempty;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A query with an empty axis has no cells, and a tuple is non-empty only where a cell is: NonEmptyCrossJoin
 * keeps nothing, as NON EMPTY keeps nothing; without either the rows stand. Analysis Services answers so.
 */
class AQueryWithoutCellsKeepsNoCrossingTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop").cube("Sales", c -> c
            .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
            .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
            .measure("Amount")).build(), store -> {
                store.fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 1).add();
                store.fact("Sales").at("Geo", "FR").at("Year", "2024").value("Amount", 2).add();
            }));

    @Test
    void nonEmptyCrossJoinKeepsNothing(World world) {
        assertThatMdx(world.run("SELECT {} ON 0, NonEmptyCrossJoin([Geo].[Geo].[Country].Members,"
                + " {[Year].[Year].[2023]}) ON 1 FROM [Sales]")).rows().isEmpty();
    }

    @Test
    void nonEmptyKeepsNothing(World world) {
        assertThatMdx(world.run("SELECT {} ON 0, NON EMPTY [Geo].[Geo].[Country].Members ON 1 FROM [Sales]"))
                .rows().isEmpty();
    }

    @Test
    void withoutEitherTheRowsStand(World world) {
        assertThatMdx(world.run("SELECT {} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]")).rows().hasSize(2);
    }

    @Test
    void withCellsTheCrossingKeepsItsTuples(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, NonEmptyCrossJoin([Geo].[Geo].[Country].Members,"
                + " {[Year].[Year].[2023]}) ON 1 FROM [Sales]")).rows().hasSize(1);
    }
}
