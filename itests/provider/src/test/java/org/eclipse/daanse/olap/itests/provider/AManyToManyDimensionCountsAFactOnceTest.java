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
package org.eclipse.daanse.olap.itests.provider;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A many-to-many dimension (Analysis Services): the balance of an account belongs to every holder of it, the bridge
 * group Holders ties accounts to customers. K1 (100) is Anna's and Ben's, K2 (50) Ben's, K3 (10) nobody's. A customer
 * shows every account it holds; a set of customers, and the whole, count each account once; an account nobody holds
 * counts only in the whole -- as the server answers for a reason bridge (All = the whole cube, Aggregate of two reasons
 * below their sum).
 */
class AManyToManyDimensionCountsAFactOnceTest {

    private static World world;

    @BeforeAll
    static void accounts() {
        CatalogDef catalog = Olap.catalog("Bank")
                .cube("Accounts", c -> c
                        .dimension("Account", d -> d.hierarchy(h -> h.allMember("All Accounts").level("Account")))
                        .dimension("Customer", d -> d.hierarchy(h -> h.allMember("All Customers").level("Customer")))
                        .measureGroup("Balances", g -> g.dimension("Account").dimensionThroughGroup("Customer",
                                "Holders").factSet("balances"))
                        .measure("Balances", "Balance", m -> {
                        })
                        .measure("Balances", "Accounts", m -> m.aggregator(AggregatorDef.Standard.COUNT))
                        .measureGroup("Holders", g -> g.dimension("Account").dimension("Customer").factSet("holders"))
                        .measure("Holders", "Holder Count", m -> m.aggregator(AggregatorDef.Standard.COUNT)))
                .build();
        world = World.of(catalog, store -> {
            store.fact("balances").at("Account", "K1").value("Balance", 100).value("Accounts", 1).add();
            store.fact("balances").at("Account", "K2").value("Balance", 50).value("Accounts", 1).add();
            store.fact("balances").at("Account", "K3").value("Balance", 10).value("Accounts", 1).add();
            store.fact("holders").at("Account", "K1").at("Customer", "Anna").value("Holder Count", 1).add();
            store.fact("holders").at("Account", "K1").at("Customer", "Ben").value("Holder Count", 1).add();
            store.fact("holders").at("Account", "K2").at("Customer", "Ben").value("Holder Count", 1).add();
        });
    }

    @AfterAll
    static void close() {
        if (world != null) {
            world.close();
        }
    }

    @Test
    void aCustomerShowsTheAccountsItHolds() {
        var result = world.run("SELECT {[Measures].[Balance], [Measures].[Accounts]} ON 0,"
                + " {[Customer].[Customer].[Anna], [Customer].[Customer].[Ben]} ON 1 FROM [Accounts]");
        assertThatMdx(result).cell(on("Measures", "Balance"), on("Customer", "Anna")).hasValue(100);
        assertThatMdx(result).cell(on("Measures", "Balance"), on("Customer", "Ben")).hasValue(150);
        assertThatMdx(result).cell(on("Measures", "Accounts"), on("Customer", "Ben")).hasValue(2);
    }

    @Test
    void theWholeCountsEveryAccountOnceAlsoTheOneNobodyHolds() {
        var result = world.run("SELECT {[Measures].[Balance]} ON 0, {[Customer].[Customer].[All Customers]} ON 1"
                + " FROM [Accounts]");
        assertThatMdx(result).cell(on("Measures", "Balance"), on("Customer", "All Customers")).hasValue(160);
    }

    @Test
    void aSetOfCustomersCountsAJointAccountOnce() {
        var result = world.run("WITH MEMBER [Customer].[Customer].[Both] AS Aggregate({[Customer].[Customer].[Anna],"
                + " [Customer].[Customer].[Ben]}) SELECT {[Measures].[Balance]} ON 0, {[Customer].[Customer].[Both]}"
                + " ON 1 FROM [Accounts]");
        assertThatMdx(result).cell(on("Measures", "Balance"), on("Customer", "Both")).hasValue(150);
    }

    @Test
    void aSlicerOfCustomersCountsAJointAccountOnce() {
        var result = world.run("SELECT {[Measures].[Balance]} ON 0 FROM [Accounts]"
                + " WHERE {[Customer].[Customer].[Anna], [Customer].[Customer].[Ben]}");
        assertThatMdx(result).cell(on("Measures", "Balance")).hasValue(150);
    }

    /** The rows a drill-through answers, each as its columns' values. */
    private static List<List<Object>> rowsOf(String drillThrough) throws Exception {
        List<List<Object>> rows = new ArrayList<>();
        try (ResultSet found = world.connection().createStatement().executeQuery(
                world.connection().parseStatement(drillThrough), Optional.empty(), null)) {
            int columns = found.getMetaData().getColumnCount();
            while (found.next()) {
                List<Object> row = new ArrayList<>();
                for (int i = 1; i <= columns; i++) {
                    row.add(found.getObject(i));
                }
                rows.add(row);
            }
        }
        return rows;
    }

    @Test
    void theRowsBehindACellShowAJointAccountOncePerHolderWhenTheHolderIsShown() throws Exception {
        // shown, the many-to-many dimension gives a row for each holder of a fact: K1 twice, Anna's and Ben's
        Assertions.assertThat(rowsOf("DRILLTHROUGH SELECT FROM [Accounts]"
                + " WHERE ([Measures].[Balance]) RETURN [Account].[Account].[Account], [Customer].[Customer].[Customer]"))
                .containsExactlyInAnyOrder(List.of("K1", "Anna"), List.of("K1", "Ben"),
                        List.of("K2", "Ben"));
        // in a cell of one holder, only that holder is shown beside the account
        Assertions.assertThat(rowsOf("DRILLTHROUGH SELECT FROM [Accounts]"
                + " WHERE ([Measures].[Balance], [Customer].[Customer].[Ben])"
                + " RETURN [Account].[Account].[Account], [Customer].[Customer].[Customer]"))
                .containsExactlyInAnyOrder(List.of("K1", "Ben"), List.of("K2", "Ben"));
        // not shown, a fact is one row, as it counts once in the cell
        Assertions.assertThat(rowsOf("DRILLTHROUGH SELECT FROM [Accounts]"
                + " WHERE ([Measures].[Balance], [Customer].[Customer].[All Customers])"
                + " RETURN [Account].[Account].[Account]"))
                .containsExactlyInAnyOrder(List.of("K1"), List.of("K2"), List.of("K3"));
    }

    @Test
    void theBridgeItselfIsAGroupOfItsOwn() {
        var result = world.run("SELECT {[Measures].[Holder Count]} ON 0, {[Customer].[Customer].[Ben]} ON 1"
                + " FROM [Accounts]");
        assertThatMdx(result).cell(on("Measures", "Holder Count"), on("Customer", "Ben")).hasValue(2);
    }
}
