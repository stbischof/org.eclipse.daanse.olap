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
package org.eclipse.daanse.olap.itests.common.query;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A key written right below a hierarchy with an All member names a member of a level below it, as in
 * [Product].[Days to Manufacture].&amp;[4]; a key no member carries is not found. The All level has no keys
 * and is not asked, so the missing member is what is reported.
 */
class AKeyBelowAHierarchyTest {

    //  H (All H, level L)    Amount
    //  ├─ x  (key 7)           10
    //  └─ y  (key 8)           20
    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Keyed")
            .cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("L")))
                    .measure("Amount"))
            .build(), store -> {
                store.members("H").addPath(MemberSpec.of(7, "x")).addPath(MemberSpec.of(8, "y"));
                store.fact("Sales").at("H", 7).value("Amount", 10).add()
                        .fact("Sales").at("H", 8).value("Amount", 20).add();
            }));

    @Test
    void theKeyNamesTheMemberBelowTheAllMember(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, {[H].[H].&[7]} ON 1 FROM [Sales]"))
                .succeeded().rows().hasNames("x");
    }

    @Test
    void aKeyNoMemberCarriesIsNotFound(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, {[H].[H].&[9]} ON 1 FROM [Sales]"))
                .failed().withMessageContaining("not found").withMessageContaining("&[9]");
    }
}
