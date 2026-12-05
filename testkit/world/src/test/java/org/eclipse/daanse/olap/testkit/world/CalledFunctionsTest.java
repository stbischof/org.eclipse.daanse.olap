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
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import org.eclipse.daanse.olap.metadata.Olap;
import org.junit.jupiter.api.Test;

class CalledFunctionsTest {

    private static World shop() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.level("State").level("City")))
                .measure("Amount")).build(),
                store -> store.fact("Sales").at("Geo", "Saxony", "Leipzig").value("Amount", 10).add());
    }

    /**
     * The members of a level are a step through the hierarchy, as {@code FunctionGroup} says of the definitions it
     * takes from the package {@code set}: {@code [Geo].[City].Members} reads {@code navigation}, {@code Children}
     * stays {@code set}.
     */
    @Test
    void theFunctionsOfAQueryComeFromItsTreeEachOnceWithTheirGroup() {
        try (World world = shop()) {
            String mdx = """
                    WITH MEMBER [Measures].[Share] AS
                           IIf(IsEmpty([Measures].[Amount]), NULL,
                               [Measures].[Amount] / Sum([Geo].CurrentMember.Parent.Children, [Measures].[Amount]))
                    SELECT {[Measures].[Share]} ON COLUMNS,
                           TopCount([Geo].[City].Members, 2, [Measures].[Amount]) ON ROWS
                    FROM [Sales]
                    """;
            var query = world.connection().parseQuery(mdx);

            assertThat(CalledFunctions.of(query, mdx)).extracting(CalledFunctions.Called::name,
                    CalledFunctions.Called::group).containsExactlyInAnyOrder(
                            tuple("IIf", "logic"), tuple("IsEmpty", "logic"), tuple("Sum", "aggregate"),
                            tuple("CurrentMember", "navigation"), tuple("Parent", "navigation"),
                            tuple("Children", "set"), tuple("TopCount", "rank"), tuple("Members", "navigation"));
        }
    }

    @Test
    void operatorsAndBracesAreSyntaxNoFunctions() {
        try (World world = shop()) {
            String mdx = "SELECT {([Measures].[Amount])} ON COLUMNS FROM [Sales] WHERE [Geo].[Saxony]";
            var query = world.connection().parseQuery(mdx);

            assertThat(CalledFunctions.of(query, mdx)).isEmpty();
        }
    }
}
