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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.provider.core.cells;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * The reader keeps its cells by coordinate, one slot per measure: a measure first read at a
 * coordinate whose cells of another measure are loaded already is booked and fetched, and the loaded cells stay. Five
 * measures grow both the slots and the rows of the coordinates read before.
 */
class TheReaderKeepsWhatItLoadedTest {

    static World shop() {
        CatalogDef catalog = Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("H", d -> d.hierarchy(h -> h.level("Leaf")))
                        .measure("M1").measure("M2").measure("M3").measure("M4").measure("M5"))
                .build();
        return World.of(catalog, store -> store
                .fact("Sales").at("H", "a").value("M1", 1).value("M2", 5).value("M3", 7).value("M4", 9)
                        .value("M5", 11).add()
                .fact("Sales").at("H", "b").value("M1", 2).value("M2", 15).value("M3", 17).value("M4", 19)
                        .value("M5", 21).add()
                .fact("Sales").at("H", "c").value("M1", 3).value("M2", 20).value("M3", 22).value("M4", 24)
                        .value("M5", 26).add());
    }

    @Test
    void aMeasureReadLaterAtACoordinateIsFetchedAndTheLoadedOneStays() {
        try (World world = shop().tracing()) {
            var result = assertThatMdx(world.run("WITH MEMBER [Measures].[Later] AS"
                    + " 'IIf([Measures].[M1] > 1, [Measures].[M5] + [Measures].[M3], [Measures].[M4] + [Measures].[M2])'"
                    + " SELECT {[Measures].[M1], [Measures].[Later]} ON 0, [H].[H].[Leaf].Members ON 1 FROM [Sales]"));
            result.cell(on("H", "a"), on("Measures", "M1")).hasValue(1.0);
            result.cell(on("H", "a"), on("Measures", "Later")).hasValue(14.0);
            result.cell(on("H", "b"), on("Measures", "M1")).hasValue(2.0);
            result.cell(on("H", "b"), on("Measures", "Later")).hasValue(38.0);
            result.cell(on("H", "c"), on("Measures", "Later")).hasValue(48.0);

            var fetches = world.trace().fetches();
            // the branch is chosen after M1 is known: the other measures come in a later fetch, at coordinates
            // whose M1 is loaded already
            assertThat(fetches).hasSizeGreaterThanOrEqualTo(2);
            // and M1 is fetched once: growing the row for the later measures kept its loaded cells
            assertThat(fetches.stream().filter(fetch -> fetch.measures().contains("M1")).count()).isEqualTo(1);
        }
    }
}
