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
package org.eclipse.daanse.olap.testkit.world.probe;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.ExprAssert;
import org.eclipse.daanse.olap.testkit.world.MemberAssert;
import org.eclipse.daanse.olap.testkit.world.MetadataAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * A level whose names repeat under different parents.
 *
 * <pre>
 * Parts
 * └── Stock
 *     ├── [Part].[Part]
 *     │   └── All Part  Count=15
 *     │       ├── P  Count=3
 *     │       │   ├── x  Count=1
 *     │       │   └── y  Count=2
 *     │       └── Q  Count=12
 *     │           ├── x  Count=4
 *     │           └── z  Count=8
 *     └── [Measures]
 *         └── Count
 * </pre>
 */
class RepeatedMemberNamesTest {

    private static final World WORLD = World.of(Olap.catalog("Parts")
            .cube("Stock", c -> c
                    .dimension("Part", d -> d.hierarchy(h -> h.level("Group").level("Item")))
                    .measure("Count"))
            .build(), store -> store
                    .fact("Stock").at("Part", "P", "x").value("Count", 1).add()
                    .fact("Stock").at("Part", "P", "y").value("Count", 2).add()
                    .fact("Stock").at("Part", "Q", "x").value("Count", 4).add()
                    .fact("Stock").at("Part", "Q", "z").value("Count", 8).add());

    @AfterAll
    static void close() {
        WORLD.close();
    }

    @Test
    void theWorldIsWhatTheJavadocShows() {
        Assertions.assertThat(WORLD.tree()).isEqualTo("""
                Parts
                └── Stock
                    ├── [Part].[Part]
                    │   └── All Part  Count=15
                    │       ├── P  Count=3
                    │       │   ├── x  Count=1
                    │       │   └── y  Count=2
                    │       └── Q  Count=12
                    │           ├── x  Count=4
                    │           └── z  Count=8
                    └── [Measures]
                        └── Count
                """);
    }

    @Test
    void membersOfTheSameNameAreDifferentMembersWithValuesOfTheirOwn() {
        QueryOutcome run = WORLD.run("SELECT {[Measures].[Count]} ON 0, [Part].[Part].[Item].Members ON 1 FROM [Stock]");

        assertThatMdx(run).rows()
                .hasUniqueNames("[Part].[Part].[P].[x]", "[Part].[Part].[P].[y]", "[Part].[Part].[Q].[x]",
                        "[Part].[Part].[Q].[z]")
                .hasNames("x", "y", "x", "z");
        assertThatMdx(run).cell("[Part].[Part].[P].[x]", "[Measures].[Count]").hasValue(1);
        assertThatMdx(run).cell("[Part].[Part].[Q].[x]", "[Measures].[Count]").hasValue(4);
        assertThatMdx(run).values(1, 2, 4, 8);
    }

    @Test
    void theLevelCountsThemApart() {
        MetadataAssert.thatCube(WORLD, "Stock").hierarchy("[Part].[Part]").level("Item")
                .hasMembers("x", "y", "x", "z").hasCardinality(4);
    }

    @Test
    void aChildIsFoundByNameUnderItsOwnParentWhateverTheCase() {
        MemberAssert.thatMember(WORLD, "[Part].[P].[X]").hasUniqueName("[Part].[Part].[P].[x]");
        MemberAssert.thatMember(WORLD, "[Part].[Q].[x]").hasUniqueName("[Part].[Part].[Q].[x]");
        ExprAssert.thatExpr(WORLD, "[Measures].[Count]").where("[Part].[P].[X]").is(1);
        ExprAssert.thatExpr(WORLD, "[Measures].[Count]").where("[Part].[Q].[X]").is(4);
    }
}
