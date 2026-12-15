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
package org.eclipse.daanse.olap.itests.function.sorting;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberKeys;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Two members whose key the data leaves open compare equal by their order key, both read as "#null": the next sort
 * key decides. Compared by unique name, they would sort by the place of their ancestors and group the states without
 * a state by territory instead of by country.
 *
 * <pre>
 * Region   Country     State
 * EMEA     Austria     #null
 * #null    Germany     #null
 * APAC     Singapore   #null
 * </pre>
 */
class MembersWithoutAKeyTieTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo")
                            .level("Region").level("Country").level("State")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "EMEA", "Austria", MemberKeys.MISSING).value("Amount", 1).add()
                    .fact("Sales").at("Geo", MemberKeys.MISSING, "Germany", MemberKeys.MISSING).value("Amount", 2).add()
                    .fact("Sales").at("Geo", "APAC", "Singapore", MemberKeys.MISSING).value("Amount", 3).add()));

    @Test
    void theCountryDecidesBetweenStatesWithoutAKey(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, "
                + "Order([Geo].[Geo].[State].Members, [Geo].[Geo].CurrentMember.OrderKey, BASC, "
                + "Ancestor([Geo].[Geo].CurrentMember, [Geo].[Geo].[Country]).OrderKey, BASC) ON 1 FROM [Sales]"))
                .rows().hasUniqueNames("[Geo].[Geo].[EMEA].[Austria].[#null]", "[Geo].[Geo].[#null].[Germany].[#null]",
                        "[Geo].[Geo].[APAC].[Singapore].[#null]");
    }
}
