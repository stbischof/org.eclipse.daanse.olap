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
package org.eclipse.daanse.olap.itests.provider.parentchild;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * {@code Descendants(m, n, LEAVES)} answers the edge of the tree down to depth n, the members n steps below m and the
 * leaves above them, as Analysis Services does; without a depth, every leaf.
 */
class LeavesAtADepthTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Office")
            .description("An office where Ben and Dora report to Ada, and Cal to Ben.")
            .cube("Sales", c -> c.description("What the staff sold, by person.")
                    .dimension("Staff", d -> d.description("Who reports to whom.")
                            .hierarchy(h -> h.parentChild().level("Staff")))
                    .measure("Amount", m -> m.description("The amount a person sold.")))
            .build(), store -> store
                    .fact("Sales").at("Staff", "Ada", "Ben", "Cal").value("Amount", 4).add()
                    .fact("Sales").at("Staff", "Ada", "Dora").value("Amount", 8).add()));

    private static String rows(String set) {
        return "SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]";
    }

    @Test
    void atDepthZeroTheMemberItself(World world) {
        assertThatMdx(world.run(rows("Descendants([Staff].[Staff].[Ada], 0, LEAVES)"))).rows().hasNames("Ada");
    }

    @Test
    void theMembersAtTheDepthAndTheLeavesAbove(World world) {
        assertThatMdx(world.run(rows("Descendants([Staff].[Staff].[Ada], 1, LEAVES)"))).rows()
                .hasNames("Ben", "Dora");
        assertThatMdx(world.run(rows("Descendants([Staff].[Staff].[Ada], 2, LEAVES)"))).rows()
                .hasNames("Cal", "Dora");
    }

    @Test
    void belowTheTreeAndWithoutADepthEveryLeaf(World world) {
        assertThatMdx(world.run(rows("Descendants([Staff].[Staff].[Ada], 5, LEAVES)"))).rows()
                .hasNames("Cal", "Dora");
        assertThatMdx(world.run(rows("Descendants([Staff].[Staff].[Ada], , LEAVES)"))).rows()
                .hasNames("Cal", "Dora");
    }
}
