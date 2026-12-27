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
package org.eclipse.daanse.olap.itests.common.axes;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * A calculated member on an axis does not change what NON EMPTY finds on the other axis: the rows are the same
 * as without it.
 */
class ACalculatedMemberOnAnAxisTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("P", d -> d.hierarchy(h -> h.level("L")))
                    .dimension("Q", d -> d.hierarchy(h -> h.noAllMember().level("L"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("P", "A").at("Q", "X").value("Amount", 1).add()
                    .fact("Sales").at("P", "B").at("Q", "X").value("Amount", 2).add()
                    .fact("Sales").at("P", "Other").at("Q", "Y").value("Amount", 3).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    @Test
    void theRowsAreTheSameWithAndWithoutTheCalculatedMember() {
        assertThatMdx(SHOP.run("SELECT {[P].[P].[A], [P].[P].[B]} ON 0, NON EMPTY [Q].[Q].Members ON 1 FROM [Sales]"))
                .rows().hasNames("X");
        assertThatMdx(SHOP.run("WITH MEMBER [P].[P].[C] AS '[P].[P].[A] + [P].[P].[B]'"
                + " SELECT {[P].[P].[A], [P].[P].[B], [P].[P].[C]} ON 0, NON EMPTY [Q].[Q].Members ON 1 FROM [Sales]"))
                .rows().hasNames("X");
    }

    /**
     * A calculated member of a time hierarchy is the exception: the other axis is worked out with it in place,
     * so NON EMPTY keeps only the rows with facts in 2024 (Q=Y), not those of every year.
     */
    @Test
    void aCalculatedMemberOfATimeHierarchyStaysInPlaceForTheOtherAxis() {
        try (World world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("T", d -> d.time().hierarchy(h -> h.allMember("All T")
                        .level("Year", l -> l.kind(LevelKind.TIME_YEARS))))
                        .dimension("Q", d -> d.hierarchy(h -> h.allMember("All Q").level("L"))).measure("Amount"))
                .build(), store -> store.fact("Sales").at("T", "2023").at("Q", "X").value("Amount", 1).add()
                        .fact("Sales").at("T", "2024").at("Q", "Y").value("Amount", 2).add())) {
            assertThatMdx(world.run("WITH MEMBER [T].[T].[Only2024] AS '([T].[T].[2024])'"
                    + " SELECT {[T].[T].[Only2024]} ON 0, NON EMPTY [Q].[Q].[L].Members ON 1 FROM [Sales]"))
                    .rows().hasNames("Y");
        }
    }
}
