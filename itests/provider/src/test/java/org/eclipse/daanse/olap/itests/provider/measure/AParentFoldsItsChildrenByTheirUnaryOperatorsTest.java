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

import java.util.Map;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.junit.jupiter.api.Test;

/**
 * A parent of a hierarchy whose members carry unary operators is the fold of its children by them, as Analysis
 * Services' UnaryOperatorColumn has it: {@code +} adds a child, {@code -} subtracts
 * it, {@code ~} leaves it out, {@code *} and {@code /} work on the total of the siblings before it, a number weighs it.
 */
class AParentFoldsItsChildrenByTheirUnaryOperatorsTest {

    private static World accounts() {
        return World.of(Olap.catalog("Finance")
                .cube("Finance", c -> c
                        .dimension("Account", d -> d.hierarchy(h -> h.allMember("All Accounts")
                                .level("Group", l -> l.property("UNARY_OPERATOR", ValueKind.STRING)
                                        .property("CUSTOM_ROLLUP", ValueKind.STRING))
                                .level("Account", l -> l.property("UNARY_OPERATOR", ValueKind.STRING))))
                        .measure("Amount"))
                .build(), store -> {
                    String[][] accounts = { { "Profit", "+", "Revenue", "+" }, { "Profit", "+", "Cost", "-" },
                            { "Profit", "+", "Memo", "~" }, { "Owned", "~", "Half", ".5" },
                            { "Owned", "~", "Whole", "1" }, { "Scaled", "~", "Base", "+" },
                            { "Scaled", "~", "Times", "*" }, { "Scaled", "~", "Over", "/" } };
                    for (String[] account : accounts) {
                        store.members("Account").addPath(
                                MemberSpec.of(account[0]).properties(Map.of("UNARY_OPERATOR", account[1])),
                                MemberSpec.of(account[2]).properties(Map.of("UNARY_OPERATOR", account[3])));
                    }
                    // a formula of its own: Profit per Owned, left out of the All member
                    store.members("Account").addPath(MemberSpec.of("Ratio").properties(Map.of("UNARY_OPERATOR", "~",
                            "CUSTOM_ROLLUP", "[Account].[Account].[Profit] / [Account].[Account].[Owned]")));
                    String[][] facts = { { "Profit", "Revenue", "100" }, { "Profit", "Cost", "30" },
                            { "Profit", "Memo", "999" }, { "Owned", "Half", "40" }, { "Owned", "Whole", "10" },
                            { "Scaled", "Base", "10" }, { "Scaled", "Times", "6" }, { "Scaled", "Over", "4" } };
                    for (String[] fact : facts) {
                        store.fact("Finance").at("Account", fact[0], fact[1]).value("Amount",
                                Double.parseDouble(fact[2])).add();
                    }
                });
    }

    private static Object cell(World world, String member) {
        return world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Finance] WHERE " + member).view().orElseThrow()
                .cell(Coord.of(0)).orElseThrow().value();
    }

    private static double amount(World world, String member) {
        return ((Number) cell(world, member)).doubleValue();
    }

    @Test
    void aChildEntersItsParentByItsOperator() {
        try (World world = accounts()) {
            // the revenue less the cost; the memo stays out
            assertThat(amount(world, "[Account].[Account].[Profit]")).isCloseTo(70, within(1e-9));
            // a weight: half of 40 and all of 10
            assertThat(amount(world, "[Account].[Account].[Owned]")).isCloseTo(30, within(1e-9));
            // in the siblings' order: (10 * 6) / 4
            assertThat(amount(world, "[Account].[Account].[Scaled]")).isCloseTo(15, within(1e-9));
            // a leaf is what its facts say, its operator says how it enters its parent
            assertThat(amount(world, "[Account].[Account].[Profit].[Cost]")).isCloseTo(30, within(1e-9));
            assertThat(amount(world, "[Account].[Account].[Profit].[Memo]")).isCloseTo(999, within(1e-9));
        }
    }

    /**
     * A measure of a group the dimension is unrelated to does not fold: its value stands at every account
     * alike, as Analysis Services applies the operators to the measure groups of the dimension only.
     */
    @Test
    void aMeasureTheDimensionIsUnrelatedToDoesNotFold() {
        try (World world = World.of(Olap.catalog("Finance")
                .cube("Finance", c -> c
                        .dimension("Account", d -> d.hierarchy(h -> h.allMember("All Accounts")
                                .level("Account", l -> l.property("UNARY_OPERATOR", ValueKind.STRING))))
                        .dimension("Region", d -> d.hierarchy(h -> h.level("Region")))
                        .measureGroup("Ledger", g -> g.dimension("Account").dimension("Region").factSet("ledger"))
                        .measure("Ledger", "Amount", m -> {
                        })
                        .measureGroup("Plan", g -> g.dimension("Region").factSet("plan"))
                        .measure("Plan", "Target", m -> {
                        }))
                .build(), store -> {
                    store.members("Account").addPath(MemberSpec.of("Revenue").properties(Map.of("UNARY_OPERATOR", "+")))
                            .addPath(MemberSpec.of("Cost").properties(Map.of("UNARY_OPERATOR", "-")));
                    store.fact("ledger").at("Account", "Revenue").at("Region", "North").value("Amount", 100).add();
                    store.fact("ledger").at("Account", "Cost").at("Region", "North").value("Amount", 30).add();
                    store.fact("plan").at("Region", "North").value("Target", 500).add();
                })) {
            assertThat(amount(world, "[Account].[Account].[All Accounts]")).isCloseTo(70, within(1e-9));
            Object target = world.run("SELECT {[Measures].[Target]} ON 0 FROM [Finance] WHERE"
                    + " [Account].[Account].[All Accounts]").view().orElseThrow().cell(Coord.of(0)).orElseThrow()
                    .value();
            assertThat(((Number) target).doubleValue()).isCloseTo(500, within(1e-9));
        }
    }

    /**
     * A member with a rollup formula of its own is that formula, not the fold of its children (Analysis
     * Services' CustomRollupColumn: an average unit price is net sales over units).
     */
    @Test
    void aMemberWithAFormulaOfItsOwnIsThatFormula() {
        try (World world = accounts()) {
            assertThat(amount(world, "[Account].[Account].[Ratio]")).isCloseTo(70.0 / 30, within(1e-9));
        }
    }

    /**
     * A formula of its own comes before the fold of another hierarchy: at a parent organization the ratio is
     * the formula there, net sales over units, not the sum of the ratios of the organizations below.
     */
    @Test
    void aFormulaOfItsOwnComesBeforeTheFoldOfAnotherHierarchy() {
        try (World world = World.of(Olap.catalog("Finance")
                .cube("Finance", c -> c
                        // the organizations first: their fold is asked about first
                        .dimension("Org", d -> d.hierarchy(h -> h.allMember("All Orgs")
                                .level("Org", l -> l.property("UNARY_OPERATOR", ValueKind.STRING))))
                        .dimension("Account", d -> d.hierarchy(h -> h.allMember("All Accounts")
                                .level("Account", l -> l.property("UNARY_OPERATOR", ValueKind.STRING)
                                        .property("CUSTOM_ROLLUP", ValueKind.STRING))))
                        .measure("Amount"))
                .build(), store -> {
                    store.members("Account").addPath(MemberSpec.of("Sales").properties(Map.of("UNARY_OPERATOR", "~")))
                            .addPath(MemberSpec.of("Units").properties(Map.of("UNARY_OPERATOR", "~")))
                            .addPath(MemberSpec.of("Price").properties(Map.of("UNARY_OPERATOR", "~", "CUSTOM_ROLLUP",
                                    "[Account].[Account].[Sales] / [Account].[Account].[Units]")));
                    store.members("Org").addPath(MemberSpec.of("East").properties(Map.of("UNARY_OPERATOR", "+")))
                            .addPath(MemberSpec.of("West").properties(Map.of("UNARY_OPERATOR", "+")));
                    store.fact("Finance").at("Account", "Sales").at("Org", "East").value("Amount", 100).add();
                    store.fact("Finance").at("Account", "Units").at("Org", "East").value("Amount", 10).add();
                    store.fact("Finance").at("Account", "Sales").at("Org", "West").value("Amount", 300).add();
                    store.fact("Finance").at("Account", "Units").at("Org", "West").value("Amount", 10).add();
                })) {
            // 400 / 20 over both organizations, not 10 + 30
            assertThat(amount(world, "([Account].[Account].[Price], [Org].[Org].[All Orgs])")).isCloseTo(20,
                    within(1e-9));
            assertThat(amount(world, "([Account].[Account].[Price], [Org].[Org].[West])")).isCloseTo(30, within(1e-9));
        }
    }

    @Test
    void theAllMemberFoldsTheRootsByTheirOperators() {
        try (World world = accounts()) {
            // Profit enters with +, Owned and Scaled are left out
            assertThat(amount(world, "[Account].[Account].[All Accounts]")).isCloseTo(70, within(1e-9));
        }
    }
}
