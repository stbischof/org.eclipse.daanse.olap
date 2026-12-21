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
package org.eclipse.daanse.olap.itests.common.slicer;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The slicer picks the facts the set covers, so a fact under two elements of the set is counted once (SSAS, both public
 * servers: a duplicate and a member with one of its descendants change nothing).
 *
 * <pre>
 * Part            Amount
 * └─ All Part       18
 *    ├─ A            7
 *    │  ├─ a1        3
 *    │  └─ a2        4
 *    ├─ B            5
 *    │  └─ b1        5
 *    └─ C            6
 *       └─ c1        6
 * </pre>
 */
class OverlappingSlicerMembersTest {

    private static final String A = "[Part].[Part].[A]";
    private static final String A1 = "[Part].[Part].[A].[a1]";
    private static final String B = "[Part].[Part].[B]";
    private static final String AMOUNT = "{[Measures].[Amount]}";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Part", d -> d.hierarchy(h -> h.level("Group").level("Item")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Part", "A", "a1").value("Amount", 3).add()
                    .fact("Sales").at("Part", "A", "a2").value("Amount", 4).add()
                    .fact("Sales").at("Part", "B", "b1").value("Amount", 5).add()
                    .fact("Sales").at("Part", "C", "c1").value("Amount", 6).add()));

    private static QueryOutcome slicedBy(World world, String slicer) {
        return world.run("SELECT " + AMOUNT + " ON 0 FROM [Sales] WHERE " + slicer);
    }

    @Test
    void twoMembersWithoutCommonFactsAddUp(World world) {
        assertThatMdx(slicedBy(world, "{" + A + ", " + B + "}")).succeeded()
                .cell(on("Measures", "Amount")).hasValue(12);
    }

    @Test
    void aMemberAloneShowsTheFactsBelowIt(World world) {
        assertThatMdx(slicedBy(world, "{" + A + "}")).cell(on("Measures", "Amount")).hasValue(7);
    }

    @Test
    void thatSameMemberTwiceCountsEveryFactOnce(World world) {
        assertThatMdx(slicedBy(world, "{" + A + ", " + A + "}")).succeeded()
                .cell(on("Measures", "Amount")).hasValue(7);
    }

    /** SSAS: {Boats, Sail Boats} in the slicer is Boats alone (p4d). */
    @Test
    void aMemberTogetherWithOneOfItsDescendantsCountsEveryFactOnce(World world) {
        assertThatMdx(slicedBy(world, "{" + A + ", " + A1 + "}")).succeeded()
                .cell(on("Measures", "Amount")).hasValue(7);
    }

    /** Aggregate is not a slicer: SSAS adds the overlap up (p4f), and so does Daanse. */
    @Nested
    class WhenACalculatedMemberAggregatesTheOverlappingSet {

    }
}
