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
package org.eclipse.daanse.olap.itests.common.drillthrough;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Which columns a drill-through answers with, and in which order.
 *
 * <p>A statement that names fields after {@code RETURN} gets exactly those, in that order. Two levels of
 * different hierarchies may carry the same name, and a measure may be named like a dimension, so the labels
 * have to stay apart from one another even where the names do not.
 *
 * <pre>
 * Shop(Sales)
 *   dimension Region   hierarchy Region   level City
 *   dimension Market   hierarchy Market   level City   -- the same level name again
 *   measure Amount
 *   measure Market                                     -- named like a dimension
 * </pre>
 */
class WhichColumnsADrillThroughReturnsTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Region", d -> d.hierarchy(h -> h.allMember("All Region").level("City")))
                    .dimension("Market", d -> d.hierarchy(h -> h.allMember("All Market").level("City")))
                    .measure("Amount")
                    .measure("Market")
                    // The action a statement without RETURN falls back to.
                    .drillThrough("Facts", true, "[Market].[Market].[City]", "[Measures].[Amount]"))
            .build(), store -> store
                    .fact("Sales").at("Region", "Berlin").at("Market", "North").value("Amount", 10)
                            .value("Market", 1).add()
                    .fact("Sales").at("Region", "Jena").at("Market", "East").value("Amount", 20)
                            .value("Market", 2).add()));

    private static List<String> columnsOf(Connection connection, String mdx) throws Exception {
        try (ResultSet rows = connection.createStatement()
                .executeQuery(connection.parseStatement(mdx), Optional.empty(), null)) {
            ResultSetMetaData meta = rows.getMetaData();
            List<String> names = new ArrayList<>();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                names.add(meta.getColumnLabel(i));
            }
            return names;
        }
    }

    /** The fields named after RETURN are the columns, and nothing else is. */
    @Test
    void theFieldsNamedAfterReturnAreTheColumns(Connection connection) throws Exception {
        assertThat(columnsOf(connection, "DRILLTHROUGH SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "RETURN [Region].[Region].[City], [Measures].[Amount]"))
                .containsExactly("City", "Amount");
    }

    /** Their order is the order they were named in, not the order of the cube. */
    @Test
    void theirOrderIsTheOrderTheyWereNamedIn(Connection connection) throws Exception {
        assertThat(columnsOf(connection, "DRILLTHROUGH SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "RETURN [Measures].[Amount], [Region].[Region].[City]"))
                .containsExactly("Amount", "City");
    }

    /** A field left out of RETURN is not a column, even where the cube has it. */
    @Test
    void aFieldLeftOutIsNoColumn(Connection connection) throws Exception {
        assertThat(columnsOf(connection, "DRILLTHROUGH SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "RETURN [Measures].[Amount]"))
                .containsExactly("Amount");
    }

    /**
     * Two levels of the same name, from two hierarchies, and a measure named like a dimension: four fields
     * whose plain names would collide in pairs, so each column is told from the others.
     */
    @Test
    void columnsThatWouldShareANameAreStillToldApart(Connection connection) throws Exception {
        List<String> columns = columnsOf(connection, "DRILLTHROUGH SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "RETURN [Region].[Region].[City], [Market].[Market].[City], [Measures].[Market], "
                + "[Measures].[Amount]");

        assertThat(columns).hasSize(4).doesNotHaveDuplicates();
    }

    /** The values stand under the columns that were asked for, in that order. */
    @Test
    void theValuesStandUnderTheColumnsAsked(Connection connection) throws Exception {
        String mdx = "DRILLTHROUGH SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "WHERE [Region].[Region].[Berlin] RETURN [Measures].[Amount], [Region].[Region].[City]";
        try (ResultSet rows = connection.createStatement()
                .executeQuery(connection.parseStatement(mdx), Optional.empty(), null)) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getDouble(1)).isEqualTo(10.0);
            assertThat(rows.getString(2)).isEqualTo("Berlin");
            assertThat(rows.next()).isFalse();
        }
    }

    /** A field the cube does not have is an error that names it, not a column quietly left out. */
    @Test
    void aFieldTheCubeDoesNotHaveIsAnErrorThatNamesIt(Connection connection) {
        String mdx = "DRILLTHROUGH SELECT {[Measures].[Amount]} ON 0 FROM [Sales] RETURN [Measures].[Nothing]";

        assertThatThrownBy(() -> connection.createStatement()
                .executeQuery(connection.parseStatement(mdx), Optional.empty(), null))
                .hasMessageContaining("Nothing");
    }

    /**
     * A statement that names no field falls back to the cube's default action, and its fields are the
     * columns. Without that fallback every dimension and every measure would be a column, which is four
     * here, so the two cannot be confused.
     */
    @Test
    void withoutReturnTheDefaultActionNamesTheColumns(Connection connection) throws Exception {
        assertThat(columnsOf(connection, "DRILLTHROUGH SELECT {[Measures].[Amount]} ON 0 FROM [Sales]"))
                .containsExactly("City", "Amount");
    }
}
