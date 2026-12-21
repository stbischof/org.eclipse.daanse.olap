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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * NON EMPTY keeps a tuple whose cell has a value. A measure that does not vanish with the facts -- a constant, a sum
 * with a constant, CoalesceEmpty with a constant -- has a value where there are no facts, so the tuple stays: Analysis
 * Services keeps every category for {@code WITH MEMBER F AS 1 ... NON EMPTY CrossJoin(Categories, {2004})}. The
 * check a cross join runs before the cells, which looks at the facts of the stored measures, applies
 * only when every measure of the query is empty without them; a product or a quotient of a stored measure is.
 *
 * <pre>
 * H: h1 (X = 4, Units = 2), h2 (no facts)        B: b1
 * </pre>
 */
class AMeasureThatOutlivesTheFactsKeepsItsRowsTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                    .dimension("B", d -> d.hierarchy(h -> h.allMember("All B").level("B")))
                    .measure("X").measure("Units"))
            .build(), store -> {
                store.fact("Sales").at("H", "h1").at("B", "b1").value("X", 4).value("Units", 2).add();
                store.members("H").add("h2");
            }));

    /** The H member of each row. */
    private static List<String> rows(World world, String formula) {
        return world.run("WITH MEMBER [Measures].[F] AS '" + formula + "' SELECT {[Measures].[F]} ON 0,"
                + " NON EMPTY CrossJoin([H].[H].[H].Members, {[B].[B].[All B]}) ON 1 FROM [Sales]")
                .view().orElseThrow().axis(1).orElseThrow().positions().stream()
                .map(position -> position.members().get(0).name()).toList();
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "1 ; h1 h2",
            "[Measures].[X] + 1 ; h1 h2",
            "CoalesceEmpty([Measures].[X], 0) ; h1 h2",
            "CoalesceEmpty([Measures].[X], [Measures].[Units]) ; h1",
            "IIf(IsEmpty([Measures].[X]), 0, [Measures].[X]) ; h1 h2",
            "[Measures].[X] * 2 ; h1",
            "[Measures].[X] - [Measures].[Units] ; h1",
            "[Measures].[X] / [Measures].[Units] ; h1",
            "-[Measures].[X] ; h1",
            "Sum({[B].[B].[b1]}, [Measures].[X]) ; h1" })
    void aRowStaysWhereTheMeasureHasAValue(String formula, String expected, World world) {
        assertThat(rows(world, formula)).containsExactly(expected.split(" "));
    }
}
