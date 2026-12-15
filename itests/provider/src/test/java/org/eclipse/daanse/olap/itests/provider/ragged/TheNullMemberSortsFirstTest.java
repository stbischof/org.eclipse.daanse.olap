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
package org.eclipse.daanse.olap.itests.provider.ragged;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.junit.jupiter.api.Test;

/**
 * The ancestor of a member below a hidden level is the null member, and the null member sorts before every other
 * member ("null is less than not null"). Ordering cities by the order key of their region puts the cities without a
 * region of their own first.
 */
class TheNullMemberSortsFirstTest {

    /**
     * Regions carry an order key, the null member has none: compared by key where both have one and by member
     * otherwise, the order is not transitive and a sort put the null member anywhere.
     */
    private static org.eclipse.daanse.olap.testkit.world.World places() {
        return org.eclipse.daanse.olap.testkit.world.World.of(org.eclipse.daanse.olap.metadata.Olap.catalog("Geo")
                .cube("Sales", c -> c
                        .dimension("Place", d -> d.hierarchy(h -> h.allMember("All Place").ragged()
                                .level("Country")
                                .level("Region", l -> l.ordered().hideMemberIf(
                                        org.eclipse.daanse.olap.metadata.model.HideMember.IF_PARENTS_NAME))
                                .level("City")))
                        .measure("Amount"))
                .build(), store -> {
                    store.members("Place")
                            .addPath(MemberSpec.of("US"), MemberSpec.of("CA").orderKey("CA"), MemberSpec.of("Alameda"))
                            .addPath(MemberSpec.of("US"), MemberSpec.of("OR").orderKey("OR"), MemberSpec.of("Salem"))
                            .addPath(MemberSpec.of("US"), MemberSpec.of("US").orderKey("US"),
                                    MemberSpec.of("Washington"))
                            .addPath(MemberSpec.of("US"), MemberSpec.of("WA").orderKey("WA"), MemberSpec.of("Tacoma"));
                    store.fact("Sales").at("Place", "US", "CA", "Alameda").value("Amount", 1).add()
                            .fact("Sales").at("Place", "US", "OR", "Salem").value("Amount", 1).add()
                            .fact("Sales").at("Place", "US", "US", "Washington").value("Amount", 1).add()
                            .fact("Sales").at("Place", "US", "WA", "Tacoma").value("Amount", 1).add();
                });
    }

    @Test
    void aCityWithoutARegionComesFirstWhenOrderedByItsRegion() {
        try (var world = places()) {
            List<String> rows = rows(world, "Order([Place].[Place].[City].Members,"
                    + " Ancestor([Place].[Place].CurrentMember, [Place].[Place].[Region]).OrderKey, BASC)");
            assertThat(rows).containsExactly("[Place].[Place].[US].[Washington]", "[Place].[Place].[US].[CA].[Alameda]",
                    "[Place].[Place].[US].[OR].[Salem]", "[Place].[Place].[US].[WA].[Tacoma]");
        }
    }

    /** Without order keys the comparison falls to the members themselves: the null member still comes first. */
    @Test
    void theNullMemberComparesBeforeEveryMember() {
        try (var world = places()) {
            org.eclipse.daanse.olap.api.element.Member ca = world.member("[Place].[Place].[US].[CA]");
            org.eclipse.daanse.olap.api.element.Member nothing = ca.getHierarchy().getNullMember();
            assertThat(nothing.compareTo(ca)).isNegative();
            assertThat(ca.compareTo(nothing)).isPositive();
            assertThat(nothing.compareTo(nothing)).isZero();
        }
    }

    private static List<String> rows(org.eclipse.daanse.olap.testkit.world.World world, String set) {
        return world.run("SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]").view().orElseThrow()
                .axis(1).orElseThrow().uniqueNames();
    }
}
