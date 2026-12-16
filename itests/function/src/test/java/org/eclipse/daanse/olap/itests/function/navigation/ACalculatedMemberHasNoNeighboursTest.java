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
package org.eclipse.daanse.olap.itests.function.navigation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * A calculated member is not among the members of its level, so it has no neighbours: PrevMember, NextMember, Lag
 * and Lead of it are the null member, which a set leaves out. A stored member keeps its neighbours.
 *
 * <pre>
 * Country  DE 10, FR 20, IT 40
 * Pair     = Aggregate({DE, FR})   (calculated)
 * </pre>
 */
class ACalculatedMemberHasNoNeighboursTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "DE").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "FR").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "IT").value("Amount", 40).add());

    private static final String PAIR =
            "WITH MEMBER [Geo].[Geo].[Pair] AS Aggregate({[Geo].[Geo].[DE], [Geo].[Geo].[FR]}) ";

    @AfterAll
    static void close() {
        SHOP.close();
    }

    private static List<String> columns(String mdx) {
        return SHOP.run(mdx).view().orElseThrow().axis(0).orElseThrow().uniqueNames();
    }

    @Test
    void theNeighboursOfACalculatedMemberAreLeftOut() {
        assertThat(columns(PAIR + "SELECT {[Geo].[Geo].[Pair].PrevMember, [Geo].[Geo].[Pair].NextMember,"
                + " [Geo].[Geo].[Pair].Lag(1), [Geo].[Geo].[Pair].Lead(1), [Geo].[Geo].[Pair].Lag(0)}"
                + " ON 0 FROM [Sales]"))
                .containsExactly("[Geo].[Geo].[Pair]");
    }

    @Test
    void theNextMemberOfACalculatedMemberIsNull() {
        assertThat(columns(PAIR + "SELECT Filter({[Geo].[Geo].[Pair]}, [Geo].[Geo].[Pair].NextMember IS NULL) ON 0"
                + " FROM [Sales]")).containsExactly("[Geo].[Geo].[Pair]");
    }

    @Test
    void aStoredMemberKeepsItsNeighbours() {
        assertThat(columns("SELECT {[Geo].[Geo].[FR].PrevMember, [Geo].[Geo].[FR].NextMember} ON 0 FROM [Sales]"))
                .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[IT]");
    }
}
