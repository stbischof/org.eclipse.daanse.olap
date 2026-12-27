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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.provider.metadata;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Keys without a natural order, such as binary values, load without error, the same key is one member, and
 * an order key places them; Hierarchize over a hierarchy without an all member leaves that order.
 */
class KeysWithoutANaturalOrderTest {

    /** A key that compares to nothing, as a binary value does. */
    record Blob(String hex) {
    }

    @Test
    void anOrderKeyPlacesMembersWhoseKeysHaveNoOrder() {
        Blob alpha = new Blob("ff");
        Blob beta = new Blob("00");
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("K", d -> d.hierarchy(h -> h.noAllMember().level("Top", l -> l.ordered()).level("Leaf")))
                .measure("Amount")).build(), store -> {
                    store.members("K").addPath(MemberSpec.of(alpha, "Alpha").orderKey(2), MemberSpec.of("a1"))
                            .addPath(MemberSpec.of(alpha, "Alpha").orderKey(2), MemberSpec.of("a2"))
                            .addPath(MemberSpec.of(beta, "Beta").orderKey(1), MemberSpec.of("b1"));
                    store.fact("Sales").at("K", alpha, "a1").value("Amount", 1).add()
                            .fact("Sales").at("K", alpha, "a2").value("Amount", 2).add()
                            .fact("Sales").at("K", beta, "b1").value("Amount", 3).add();
                }).config("compareSiblingsByOrderKey", true)) {
            String rows = "SELECT {[Measures].[Amount]} ON 0, %s ON 1 FROM [Sales]";
            assertThatMdx(world.run(rows.formatted("[K].[K].[Top].Members"))).rows().hasNames("Beta", "Alpha");
            assertThatMdx(world.run(rows.formatted("Hierarchize([K].[K].Members)")))
                    .rows().hasNames("Beta", "b1", "Alpha", "a1", "a2");
            assertThatMdx(world.run(rows.formatted("[K].[K].[Top].Members"))).values(3.0, 3.0);
        }
    }
}
