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
package org.eclipse.daanse.olap.itests.common.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.api.access.HierarchyAccess;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A role with a band of levels, joined with others.
 *
 * <pre>
 * Geo: All > Top (t1, t2) > Middle (m1 under t1, m2 under t2) > Low (l1 under m1, l2 under m2)
 * Band: top = bottom = Middle, m1 open, rolled up in part     N: nothing     V: the hierarchy whole
 * </pre>
 *
 * Joined with a role that sees nothing, the band stays exactly the band: the members of the middle level are
 * the one opened, and nothing above or below is listed. Joined with a role that sees the hierarchy whole,
 * the band is gone.
 */
class ARoleWithABandOfLevelsJoinedWithOthersTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Top").level("Middle").level("Low")))
                    .measure("Sold"))
            .role("Band", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                    .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, h -> h.topLevel("[Geo].[Geo].[Middle]").bottomLevel("[Geo].[Geo].[Middle]")
                            .rollup(Access.Rollup.PARTIAL).member("[Geo].[Geo].[t1].[m1]", Access.Member.ALL))))
            .role("N", r -> r.catalog(Access.Catalog.NONE))
            .role("V", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g.hierarchy("[Geo].[Geo]", Access.Hierarchy.ALL)))
            .unionRole("BandN", "Band", "N").unionRole("BandV", "Band", "V")
            .build(), store -> store
                    .fact("Sales").at("Geo", "t1", "m1", "l1").value("Sold", 1).add()
                    .fact("Sales").at("Geo", "t2", "m2", "l2").value("Sold", 2).add()));

    private static final String MIDDLE = "SELECT {[Measures].[Sold]} ON 0, [Geo].[Geo].[Middle].Members ON 1 FROM [Sales]";

    /** The band alone: the middle level lists the member opened, and no other level lists anything. */
    @Test
    void theBandAlone(World world) {
        assertThatMdx(world.run(MIDDLE, "Band")).rows().hasNames("m1");
        assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, [Geo].[Geo].[Low].Members ON 1 FROM [Sales]", "Band")).rows().isEmpty();
    }

    /** Joined with a role that sees nothing, exactly the band stays. */
    @Test
    void joinedWithNothingExactlyTheBandStays(World world) {
        Hierarchy geo = world.member("[Geo].[Geo].[All Geo]").getHierarchy();
        HierarchyAccess access = world.connection("BandN").getRole().getAccessDetails(geo);

        assertThat(access.getTopLevelDepth()).isEqualTo(2);
        assertThat(access.getBottomLevelDepth()).isEqualTo(2);
        assertThatMdx(world.run(MIDDLE, "BandN")).rows().hasNames("m1");
        assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, [Geo].[Geo].[Low].Members ON 1 FROM [Sales]", "BandN")).rows().isEmpty();
    }

    /** Joined with a role that sees the hierarchy whole, the band is gone. */
    @Test
    void joinedWithTheWholeTheBandIsGone(World world) {
        assertThatMdx(world.run(MIDDLE, "BandV")).rows().hasNames("m1", "m2");
        assertThatMdx(world.run("SELECT {[Measures].[Sold]} ON 0, [Geo].[Geo].[Low].Members ON 1 FROM [Sales]", "BandV")).rows().hasNames("l1", "l2");
    }
}
