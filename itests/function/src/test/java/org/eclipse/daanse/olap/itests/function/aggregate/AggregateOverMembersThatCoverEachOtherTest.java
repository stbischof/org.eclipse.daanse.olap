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
package org.eclipse.daanse.olap.itests.function.aggregate;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A calculated member over Aggregate counts in the slicer the facts its set covers: a member below another one of the
 * set adds nothing, a member named twice counts twice. The same member on an axis adds up every member of its set.
 * Analysis Services answers so: Aggregate({Boats, Sail Boats}) slices as Boats and shows as their sum;
 * Aggregate({Sail Boats, Sail Boats}) is twice Sail Boats in both places.
 *
 * <pre>
 * Geo: DE (Berlin 10, Jena 20), FR (Paris 40)          Sold
 * </pre>
 */
class AggregateOverMembersThatCoverEachOtherTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .measure("Sold"))
            .build(), store -> {
                store.fact("Sales").at("Geo", "DE", "Berlin").value("Sold", 10).add();
                store.fact("Sales").at("Geo", "DE", "Jena").value("Sold", 20).add();
                store.fact("Sales").at("Geo", "FR", "Paris").value("Sold", 40).add();
            }));

    private static String sliced(String set) {
        return "WITH MEMBER [Geo].[Geo].[X] AS 'Aggregate(" + set + ")' SELECT {[Measures].[Sold]} ON 0 FROM [Sales]"
                + " WHERE [Geo].[Geo].[X]";
    }

    private static String shown(String set) {
        return "WITH MEMBER [Geo].[Geo].[X] AS 'Aggregate(" + set + ")' SELECT {[Measures].[Sold]} ON 0,"
                + " {[Geo].[Geo].[X]} ON 1 FROM [Sales]";
    }

    @Test
    void inTheSlicerAMemberBesideTheAllMemberIsTheTotal(World world) {
        assertThatMdx(world.run(sliced("{[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[All Geo]}")))
                .cell(on("Measures", "Sold")).hasValue(70);
    }

    @Test
    void inTheSlicerACityBesideItsCountryIsTheCountry(World world) {
        assertThatMdx(world.run(sliced("{[Geo].[Geo].[DE], [Geo].[Geo].[DE].[Jena], [Geo].[Geo].[FR].[Paris]}")))
                .cell(on("Measures", "Sold")).hasValue(70);
    }

    @Test
    void inTheSlicerAMemberNamedTwiceCountsTwice(World world) {
        assertThatMdx(world.run(sliced("{[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[DE].[Berlin]}")))
                .cell(on("Measures", "Sold")).hasValue(20);
    }

    @Test
    void onAnAxisEveryMemberAddsUp(World world) {
        assertThatMdx(world.run(shown("{[Geo].[Geo].[DE], [Geo].[Geo].[DE].[Jena]}")))
                .cell(on("Geo", "X"), on("Measures", "Sold")).hasValue(50);
        assertThatMdx(world.run(shown("{[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[All Geo]}")))
                .cell(on("Geo", "X"), on("Measures", "Sold")).hasValue(80);
    }
}
