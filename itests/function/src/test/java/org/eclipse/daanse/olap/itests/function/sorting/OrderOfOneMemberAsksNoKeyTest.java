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
package org.eclipse.daanse.olap.itests.function.sorting;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A set of one member, or none, is in order without its key: Order does not evaluate the key there. In Analysis
 * Services, under a slicer of two genders the key [Gender].CurrentMember.Name fails for the years, and answers for one
 * year and for none. Mondrian sorted a list of one without its key and evaluated it for an iterable.
 *
 * <pre>
 * Year: 2024, 2025        Gender: F, M        Sold
 * 2024 F 10, 2024 M 20, 2025 F 5
 * </pre>
 */
class OrderOfOneMemberAsksNoKeyTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop").cube("Sales", c -> c
            .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Years").level("Year")))
            .dimension("Gender", d -> d.hierarchy(h -> h.allMember("All Genders").level("Gender")))
            .measure("Sold")).build(), store -> {
                store.fact("Sales").at("Year", "2024").at("Gender", "F").value("Sold", 10).add();
                store.fact("Sales").at("Year", "2024").at("Gender", "M").value("Sold", 20).add();
                store.fact("Sales").at("Year", "2025").at("Gender", "F").value("Sold", 5).add();
            }));

    private static String ordered(String set) {
        return "SELECT {[Measures].[Sold]} ON 0, Order(" + set + ", [Gender].[Gender].CurrentMember.Name, BASC) ON 1"
                + " FROM [Sales] WHERE {[Gender].[Gender].[F], [Gender].[Gender].[M]}";
    }

    @Test
    void oneMemberIsInOrderWithoutItsKey(World world) {
        assertThatMdx(world.run(ordered("{[Year].[Year].[2024]}"))).rows().hasSize(1);
        assertThatMdx(world.run(ordered("Filter([Year].[Year].[Year].Members, 1 = 0)"))).rows().isEmpty();
    }

    @Test
    void twoMembersAskTheKeyAndTheSetSlicerRefusesIt(World world) {
        MdxAssert.that(world, ordered("[Year].[Year].[Year].Members")).fails()
                .withMessageContaining("CURRENTMEMBER failed because the coordinate for the '[Gender].[Gender]'");
    }
}
