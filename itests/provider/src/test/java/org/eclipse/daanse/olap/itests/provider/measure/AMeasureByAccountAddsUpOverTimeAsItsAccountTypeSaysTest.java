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
package org.eclipse.daanse.olap.itests.provider.measure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.junit.jupiter.api.Test;

/**
 * Analysis Services' ByAccount: over time a cell takes what the
 * account type of its account says, through the catalog's account types -- an asset its last month, a revenue the sum
 * of its months; an account without a type, the All member, and a catalog without account types sum.
 *
 * <pre>
 * Account  type     2024-M1  2024-M2
 * Cash     Assets   100      150
 * Sales    Revenue   10       20
 * </pre>
 */
class AMeasureByAccountAddsUpOverTimeAsItsAccountTypeSaysTest {

    private static World accounts(List<AggregatorDef.ByAccount.AccountType> types) {
        return World.of(Olap.catalog("Finance")
                .cube("Finance", c -> c
                        .dimension("Time", d -> d.time().hierarchy(h -> h.level("Year").level("Month")))
                        .dimension("Account", d -> d.hierarchy(h -> h.allMember("All Accounts")
                                .level("Account", l -> l.property("Account Type", ValueKind.STRING))))
                        .measure("Amount", m -> m.aggregator(new AggregatorDef.ByAccount("Account", "Account Type",
                                types))))
                .build(), store -> {
                    store.members("Account")
                            .addPath(MemberSpec.of("Cash").properties(Map.of("Account Type", "Assets")))
                            .addPath(MemberSpec.of("Sales").properties(Map.of("Account Type", "Revenue")));
                    for (String[] fact : new String[][] { { "Cash", "M1", "100" }, { "Cash", "M2", "150" },
                            { "Sales", "M1", "10" }, { "Sales", "M2", "20" } }) {
                        store.fact("Finance").at("Account", fact[0]).at("Time", "2024", fact[1])
                                .value("Amount", Double.parseDouble(fact[2])).add();
                    }
                });
    }

    /** The asset and the revenue type as Analysis Services' default account types name them, with their aliases. */
    private static final List<AggregatorDef.ByAccount.AccountType> TYPES = List.of(
            new AggregatorDef.ByAccount.AccountType("Asset", List.of("Assets"), AggregatorDef.OverTime.LAST_NON_EMPTY),
            new AggregatorDef.ByAccount.AccountType("Income", List.of("Revenue"), AggregatorDef.Standard.SUM));

    private static double cell(World world, String where) {
        return ((Number) world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Finance] WHERE " + where).view()
                .orElseThrow().cell(Coord.of(0)).orElseThrow().value()).doubleValue();
    }

    @Test
    void anAssetIsItsLastMonthARevenueTheSumOfItsMonths() {
        try (World world = accounts(TYPES)) {
            assertThat(cell(world, "([Account].[Account].[Cash], [Time].[Time].[2024])")).isCloseTo(150, within(1e-9));
            assertThat(cell(world, "([Account].[Account].[Sales], [Time].[Time].[2024])")).isCloseTo(30, within(1e-9));
            // a month is what its facts say
            assertThat(cell(world, "([Account].[Account].[Cash], [Time].[Time].[2024].[M1])")).isCloseTo(100,
                    within(1e-9));
            // the All member has no account type: it sums
            assertThat(cell(world, "([Account].[Account].[All Accounts], [Time].[Time].[2024])")).isCloseTo(280,
                    within(1e-9));
        }
    }

    @Test
    void withoutAccountTypesEveryAccountSums() {
        try (World world = accounts(List.of())) {
            assertThat(cell(world, "([Account].[Account].[Cash], [Time].[Time].[2024])")).isCloseTo(250, within(1e-9));
            assertThat(cell(world, "([Account].[Account].[Sales], [Time].[Time].[2024])")).isCloseTo(30, within(1e-9));
        }
    }
}
