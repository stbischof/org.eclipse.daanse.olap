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
package org.eclipse.daanse.olap.itests.common.nullsemantics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * What an empty cell is in MDX, and what arithmetic and IsEmpty make of it.
 *
 * <pre>
 * Geo (All Geo) > Country: DE (Amount 10, Zero 0), FR (Zero 0, no Amount)
 * </pre>
 */
class EmptyCellsInMdxTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .measure("Amount").measure("Zero", m -> m.formatString("#.0"))).build(), store -> store
                        .fact("Sales").at("Geo", "DE").value("Amount", 10).value("Zero", 0).add()
                        .fact("Sales").at("Geo", "FR").value("Zero", 0).add());
    }

    @Test
    void anEmptyCellIsNullAndAZeroIsAZero() {
        try (World world = world()) {
            var result = world.run("WITH MEMBER [Measures].[N] AS 'NULL' SELECT {[Measures].[Amount], [Measures].[Zero], [Measures].[N]} ON 0, "
                    + "{[Geo].[Geo].[FR], [Geo].[Geo].[All Geo]} ON 1 FROM [Sales]");
            assertThatMdx(result).cell(on("Geo", "FR"), on("Measures", "Amount")).isEmpty();
            assertThatMdx(result).cell(on("Geo", "FR"), on("Measures", "N")).isEmpty();
            assertThatMdx(result).cell(on("Geo", "FR"), on("Measures", "Zero")).hasValue(0).isFormattedAs(".0");
            assertThatMdx(result).cell(on("Geo", "All Geo"), on("Measures", "Zero")).hasValue(0);
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = { "NULL + 1; 1", "NULL - 1; -1", "NULL + NULL; ", "NULL * 2; ", "NULL / 2; " })
    void arithmeticWithAnEmptyOperandFollowsSsas(String formula, Double expected) {
        try (World world = world()) {
            var result = world.run("WITH MEMBER [Measures].[X] AS '" + formula + "' SELECT {[Measures].[X]} ON 0 FROM [Sales]");
            if (expected == null) {
                assertThatMdx(result).cell(on("Measures", "X")).isEmpty();
            } else {
                assertThatMdx(result).cell(on("Measures", "X")).hasNumber(expected);
            }
        }
    }

    @Test
    void isEmptyIsTrueForAnEmptyCellAndItsOwnCellIsNotEmpty() {
        try (World world = world()) {
            var result = world.run("WITH MEMBER [Measures].[E] AS 'IsEmpty([Measures].[Amount])' "
                    + "SELECT {[Measures].[E]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]");
            assertThatMdx(result).cell(on("Geo", "FR"), on("Measures", "E")).hasValue(true);
            assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "E")).hasValue(false);
            var filtered = world.run("SELECT {[Measures].[Amount]} ON 0, Filter([Geo].[Geo].[Country].Members, "
                    + "Not IsEmpty([Measures].[Amount])) ON 1 FROM [Sales]");
            assertThat(filtered.view().orElseThrow().axis(1).orElseThrow().uniqueNames()).containsExactly("[Geo].[Geo].[DE]");
        }
    }

    @Test
    void theParentOfTheAllMemberIsTheNullMember() {
        try (World world = world()) {
            var result = world.run("WITH MEMBER [Measures].[P] AS '[Geo].[Geo].[All Geo].Parent.Name' "
                    + "MEMBER [Measures].[I] AS 'IIf([Geo].[Geo].[All Geo].Parent IS NULL, 1, 0)' "
                    + "SELECT {[Measures].[P], [Measures].[I]} ON 0 FROM [Sales]");
            assertThatMdx(result).cell(on("Measures", "P")).isEmpty();   // the null member has no name in MDX
            assertThatMdx(result).cell(on("Measures", "I")).hasValue(1);
        }
    }
}
