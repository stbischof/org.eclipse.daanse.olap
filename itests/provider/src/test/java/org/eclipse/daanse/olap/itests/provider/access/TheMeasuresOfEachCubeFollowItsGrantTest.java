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
package org.eclipse.daanse.olap.itests.provider.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * The measures of each cube are a hierarchy of their own, though every cube names it [Measures]: a grant on the
 * measures of one cube says nothing about another's, whichever cube is granted first, as in Mondrian, where a cube's
 * measures dimension equals only itself.
 *
 * <pre>
 * Store   Geo DE, Amount 1
 * Online  Geo DE, Amount 2
 * </pre>
 */
class TheMeasuresOfEachCubeFollowItsGrantTest {

    static final World RETAIL = World.of(Olap.catalog("Retail")
            .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
            .cube("Store", c -> c.dimension("Geo", "Geo").measure("Amount"))
            .cube("Online", c -> c.dimension("Geo", "Geo").measure("Amount"))
            .role("EachItsMeasures", r -> r.catalog(Access.Catalog.NONE)
                    .cube("Store", Access.Cube.CUSTOM, g -> g.hierarchy("[Geo].[Geo]", Access.Hierarchy.ALL)
                            .hierarchy("[Measures]", Access.Hierarchy.ALL))
                    .cube("Online", Access.Cube.CUSTOM, g -> g.hierarchy("[Geo].[Geo]", Access.Hierarchy.ALL)
                            .hierarchy("[Measures]", Access.Hierarchy.ALL)))
            .role("StoreMeasuresOnly", r -> r.catalog(Access.Catalog.NONE)
                    .cube("Store", Access.Cube.CUSTOM, g -> g.hierarchy("[Measures]", Access.Hierarchy.ALL))
                    .cube("Online", Access.Cube.CUSTOM, g -> g.hierarchy("[Measures]", Access.Hierarchy.NONE)))
            .role("OnlineMeasuresOnly", r -> r.catalog(Access.Catalog.NONE)
                    .cube("Store", Access.Cube.CUSTOM, g -> g.hierarchy("[Measures]", Access.Hierarchy.NONE))
                    .cube("Online", Access.Cube.CUSTOM, g -> g.hierarchy("[Measures]", Access.Hierarchy.ALL)))
            .build(), store -> store
                    .fact("Store").at("Geo", "DE").value("Amount", 1).add()
                    .fact("Online").at("Geo", "DE").value("Amount", 2).add());

    @AfterAll
    static void close() {
        RETAIL.close();
    }

    private static List<String> measures(String cube, String role) {
        var outcome = RETAIL.run("SELECT {[Measures].Members} ON 0 FROM [" + cube + "]", role);
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure())).axis(0).orElseThrow()
                .uniqueNames();
    }

    @Test
    void aRoleOpeningTheMeasuresOfBothCubesSeesThemInBoth() {
        assertThat(measures("Store", "EachItsMeasures")).containsExactly("[Measures].[Amount]");
        assertThat(measures("Online", "EachItsMeasures")).containsExactly("[Measures].[Amount]");
    }

    @Test
    void theGrantOfTheFirstCubeDoesNotOpenTheSecond() {
        assertThat(measures("Store", "StoreMeasuresOnly")).containsExactly("[Measures].[Amount]");
        var closed = RETAIL.run("SELECT {[Measures].Members} ON 0 FROM [Online]", "StoreMeasuresOnly");
        assertThat(closed.succeeded()).as(closed.toString()).isFalse();
    }

    @Test
    void theGrantOfTheSecondCubeDoesNotOpenTheFirst() {
        assertThat(measures("Online", "OnlineMeasuresOnly")).containsExactly("[Measures].[Amount]");
        var closed = RETAIL.run("SELECT {[Measures].Members} ON 0 FROM [Store]", "OnlineMeasuresOnly");
        assertThat(closed.succeeded()).as(closed.toString()).isFalse();
    }
}
