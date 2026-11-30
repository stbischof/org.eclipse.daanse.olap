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
package org.eclipse.daanse.olap.function;

import java.util.Optional;

import org.eclipse.daanse.mdx.parser.ccc.CCCMdxParserProvider;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.function.services.standard.StandardFunctions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.provider.core.OlapProvider;
import org.eclipse.daanse.olap.provider.core.ProviderContext;
import org.eclipse.daanse.olap.provider.memory.MemoryStore;

/**
 * The catalog every contract in this module evaluates against. It is served by the
 * in-memory provider, without a database, and is small enough to check every expected
 * value by hand.
 *
 * <pre>
 * Cube [Test]
 *
 * [Geo]        levels (All), Region, City; values are [Amount]
 *              All Geo (150)
 *                North (30)   -&gt; A (10), B (20)
 *                South (120)  -&gt; C (30), D (40), E (50)
 *
 * [Time]       time dimension; levels (All), Year (TIME_YEARS), Quarter (TIME_QUARTERS),
 *              Month (TIME_MONTHS)
 *              All Time
 *                2023         -&gt; Q1..Q4, each with its three months Jan..Dec
 *                2024         -&gt; Q1 only (Jan, Feb, Mar)
 *
 * [Sparse]     levels (All), Group, Leaf
 *              All Sparse
 *                X            -&gt; X1
 *                Y               (no child: a leaf on the Group level)
 *
 * [Measures]   [Amount]   a value for every city
 *              [Gaps]     A = 10, D = 30, NULL for B, C and E;
 *                         so North = 10, South = 30, All Geo = 40
 * </pre>
 *
 * <p>One KPI, {@code Coverage}: value and trend are {@code [Measures].[Amount]}; goal, status and
 * weight are {@code [Measures].[Gaps]}; the current time member is
 * {@code [Time].[All Time].[2024].[Q1].[Jan]}.
 *
 * <p>Only city cells hold values. A cell above the cities is the sum of the non-NULL cities
 * below it, and NULL when all of them are NULL, so
 * {@code Sum([Geo].[All Geo].[South].Children, [Measures].[Amount])} is {@code 120}. North is
 * not a leaf.
 *
 * <p>The values do not vary by {@code [Time]} or {@code [Sparse]}. Every member of these two
 * hierarchies, at any level, therefore sees the full value:
 * {@code ([Time].[All Time].[2023].[Q1].[Jan], [Measures].[Amount])} is {@code 150}, and a sum
 * over the twelve months of 2023 is {@code 1800}. Values are not additive along {@code [Time]}.
 *
 * <p>The default member of {@code [Geo]}, {@code [Time]} and {@code [Sparse]} is the All
 * member. {@code [Measures]} has no All member; its default is {@code [Measures].[Amount]}.
 * A value case of a contract is evaluated in this default context.
 *
 * <p>Unique names: a hierarchy is {@code [Dim].[Hier]}, here {@code [Geo].[Geo]},
 * {@code [Time].[Time]} and {@code [Sparse].[Sparse]}; the measures are {@code [Measures]}. The
 * unique name of a member is its path without the All member, {@code [Geo].[Geo].[South].[C]}
 * and {@code [Time].[Time].[2024].[Q1].[Jan]}. MDX also reaches a member by its dimension and
 * through the All member, {@code [Geo].[All Geo].[South].[C]}, which is how the contracts write
 * it. Month names repeat across years, so only the path is unambiguous. Members keep their
 * declaration order.
 *
 * <p>Both measures sum and have no format string, which prints a number as it is ({@code 120},
 * {@code 2.5}). A calculated member takes the format of the measures in its formula; without any
 * it prints in the {@code Standard} format, rounded and with thousands separators. A contract
 * that pins a fraction or a large number names its {@code FORMAT_STRING}.
 */
public final class TestCatalogs {

    /** The name of the one cube. */
    public static final String CUBE_NAME = "Test";

    /** The name of the one KPI. */
    public static final String KPI_NAME = "Coverage";

    private static final String AMOUNT = "[Measures].[Amount]";
    private static final String GAPS = "[Measures].[Gaps]";

    /** Switch for stage B: {@code false} makes {@link #connection()} empty for every contract. */
    private static final boolean CONTRACTS_USE_THIS_CATALOG = true;

    private static Connection connection;

    private TestCatalogs() {
    }

    /** A connection over this catalog, shared by every contract in this module. */
    public static synchronized Optional<Connection> connection() {
        if (!CONTRACTS_USE_THIS_CATALOG) {
            return Optional.empty();
        }
        if (connection == null) {
            connection = context().getConnectionWithDefaultRole();
        }
        return Optional.of(connection);
    }

    /** The description of this catalog. */
    public static CatalogDef catalog() {
        return Olap.catalog(CUBE_NAME)
                .cube(CUBE_NAME, c -> c
                        .dimension("Geo", d -> d.hierarchy(h -> h.level("Region").level("City")))
                        // Time functions such as Ytd, ParallelPeriod and OpeningPeriod find levels by kind.
                        .dimension("Time", d -> d.time().hierarchy(h -> h
                                .level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                                .level("Quarter", l -> l.kind(LevelKind.TIME_QUARTERS))
                                .level("Month", l -> l.kind(LevelKind.TIME_MONTHS))))
                        .dimension("Sparse", d -> d.hierarchy(h -> h.level("Group").level("Leaf")))
                        .measure("Amount")
                        .measure("Gaps")
                        .kpi(KPI_NAME, k -> k.value(AMOUNT).goal(GAPS).status(GAPS).trend(AMOUNT).weight(GAPS)
                                .currentTimeMember("[Time].[All Time].[2024].[Q1].[Jan]")))
                .build();
    }

    /** A new context over this catalog. */
    public static ProviderContext context() {
        CatalogDef catalog = catalog();
        MemoryStore store = MemoryStore.of(catalog);

        store.members("Geo")
                .add("North", "A").add("North", "B")
                .add("South", "C").add("South", "D").add("South", "E");

        MemoryStore.Members time = store.members("Time");
        String[][] quarters = { { "Jan", "Feb", "Mar" }, { "Apr", "May", "Jun" }, { "Jul", "Aug", "Sep" },
                { "Oct", "Nov", "Dec" } };
        for (int q = 0; q < quarters.length; q++) {
            for (String month : quarters[q]) {
                time.add("2023", "Q" + (q + 1), month);
            }
        }
        // 2024 ends after Q1, so that time functions meet a period without counterpart.
        for (String month : quarters[0]) {
            time.add("2024", "Q1", month);
        }

        store.members("Sparse").add("X", "X1").add("Y");

        // The facts name a city only: the values do not vary by [Time] or [Sparse].
        store.fact(CUBE_NAME).at("Geo", "North", "A").value("Amount", 10).value("Gaps", 10).add();
        store.fact(CUBE_NAME).at("Geo", "North", "B").value("Amount", 20).add();
        store.fact(CUBE_NAME).at("Geo", "South", "C").value("Amount", 30).add();
        // [Gaps] has no value for B, C and E, so NULL cases have empty cells to read.
        store.fact(CUBE_NAME).at("Geo", "South", "D").value("Amount", 40).value("Gaps", 30).add();
        store.fact(CUBE_NAME).at("Geo", "South", "E").value("Amount", 50).add();

        return OlapProvider.context(catalog).members(store).cells(store)
                .functions(StandardFunctions.standard()).parser(new CCCMdxParserProvider()).start();
    }
}
