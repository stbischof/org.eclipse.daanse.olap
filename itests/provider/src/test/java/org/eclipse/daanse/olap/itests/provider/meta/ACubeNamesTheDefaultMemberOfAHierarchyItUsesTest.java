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
package org.eclipse.daanse.olap.itests.provider.meta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.MemberRef;
import org.junit.jupiter.api.Test;

/**
 * A cube names the default member of a hierarchy it uses, apart from the hierarchy's own (Analysis Services:
 * {@code ALTER CUBE CURRENTCUBE UPDATE DIMENSION ..., DEFAULT_MEMBER = ...} in a cube's script; a currency
 * without an All member stands at US Dollar). The cube stands there; another cube over the same dimension
 * stands where the hierarchy does.
 */
class ACubeNamesTheDefaultMemberOfAHierarchyItUsesTest {

    private static World world() {
        return World.of(Olap.catalog("Rates")
                .dimension("Currency", d -> d.hierarchy("Currency", h -> h.noAllMember().level("Currency")))
                .cube("Sales", c -> c
                        .dimension("Currency", "Currency",
                                u -> u.defaultMember("Currency", "[Currency].[Currency].[USD]").hideHierarchy("Currency"))
                        .measure("Amount"))
                .cube("Costs", c -> c.dimension("Currency", "Currency").measure("Cost"))
                .build(), store -> store
                        .fact("Sales").at("Currency", "EUR").value("Amount", 1).add()
                        .fact("Sales").at("Currency", "USD").value("Amount", 2).add()
                        .fact("Costs").at("Currency", "EUR").value("Cost", 3).add()
                        .fact("Costs").at("Currency", "USD").value("Cost", 4).add());
    }

    @Test
    void theCubeStandsAtTheMemberItNames() {
        try (World world = world()) {
            assertThatMdx(world.run("SELECT FROM [Sales]")).cell(new MemberRef[0]).hasValue(2);
            var currency = world.cube("Sales").getHierarchies().stream()
                    .filter(h -> h.getName().equals("Currency")).findFirst().orElseThrow();
            assertThat(currency.getDefaultMember().getName()).isEqualTo("USD");
            // naming a default leaves what else the usage says of the hierarchy
            assertThat(currency.isVisible()).isFalse();
        }
    }

    @Test
    void anotherCubeOverTheDimensionStandsWhereTheHierarchyDoes() {
        try (World world = world()) {
            assertThatMdx(world.run("SELECT FROM [Costs]")).cell(new MemberRef[0]).hasValue(3);
        }
    }
}
