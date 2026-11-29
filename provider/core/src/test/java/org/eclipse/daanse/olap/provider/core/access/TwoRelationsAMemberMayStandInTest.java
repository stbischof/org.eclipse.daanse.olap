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
package org.eclipse.daanse.olap.provider.core.access;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.junit.jupiter.api.Test;

/**
 * The two relations a member may have to another, and why they are not one.
 *
 * <p>A member <em>shows</em> another when it is a member of its own with a value of its own -- what a role
 * sees rolled up over the children it may see, a visual total. A member <em>stands for</em> another when it is
 * the same member seen from a cube. Following both at once would read the first as the second, and whoever
 * compares members has to say which one it means.
 *
 * <pre>
 * Geo              Amount
 * All Geo            30
 * └─ DE              30     granted, rolled up in part
 *    ├─ Berlin       10
 *    └─ Jena         20     locked away
 * </pre>
 */
class TwoRelationsAMemberMayStandInTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount"))
            .role("Partial", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[DE]", Access.Member.ALL)
                            .member("[Geo].[DE].[Jena]", Access.Member.NONE))))
            .build();

    static ProviderProbe probe() {
        return ProviderProbe.of(SHOP).filledWith(store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add());
    }

    @Test
    void whatARoleShowsSaysWhichMemberItShows() {
        try (ProviderProbe probe = probe()) {
            Member stored = probe.member("Sales", "[Geo].[DE]");
            Member seen = probe.reader("Partial").substitute(stored);

            assertThat(seen.shows()).isSameAs(stored);
        }
    }

    /** The other relation says nothing here: what a role shows is no cube's view of another member. */
    @Test
    void whatARoleShowsStandsForItself() {
        try (ProviderProbe probe = probe()) {
            Member seen = probe.reader("Partial").substitute(probe.member("Sales", "[Geo].[DE]"));

            assertThat(seen.standsFor()).isSameAs(seen);
        }
    }

    @Test
    void anOrdinaryMemberShowsAndStandsForItself() {
        try (ProviderProbe probe = probe()) {
            Member berlin = probe.member("Sales", "[Geo].[DE].[Berlin]");

            assertThat(berlin.shows()).isSameAs(berlin);
            assertThat(berlin.standsFor()).isSameAs(berlin);
        }
    }
}
