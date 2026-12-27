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
import java.util.Optional;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Which rows a drill-through hands back when a statement asks for a window of them.
 *
 * <p>Twenty-nine facts stand behind one cell, numbered one to twenty-nine so that a row says where it sat.
 * A statement may name the row to start at and how many rows at most, and the two have to work in that
 * order: starting at the twentieth of twenty-nine leaves ten, and asking for ten from the sixth leaves ten
 * and not five. A limit of none, and a limit larger than there are rows, both hand back all of them.
 */
class ADrillThroughHandsBackTheWindowAskedForTest {

    private static final int FACTS = 29;

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Row", d -> d.hierarchy(h -> h.allMember("All Rows").level("Row")))
                    .measure("Amount"))
            .build(), store -> {
                for (int i = 1; i <= FACTS; i++) {
                    store.fact("Sales").at("Row", "r" + i).value("Amount", i).add();
                }
            }));

    private static int rowsOf(World world, String prefix) throws Exception {
        Connection connection = world.connection();
        String mdx = "DRILLTHROUGH " + prefix + "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";
        int seen = 0;
        try (ResultSet rows = connection.createStatement()
                .executeQuery(connection.parseStatement(mdx), Optional.empty(), null)) {
            while (rows.next()) {
                seen++;
            }
        }
        return seen;
    }

    /** Without a window every fact behind the cell is a row. */
    @Test
    void withoutAWindowEveryFactIsARow(World world) throws Exception {
        assertThat(rowsOf(world, "")).isEqualTo(FACTS);
    }

    /** Starting at the twentieth row leaves the ten from there on. */
    @Test
    void startingAtTheTwentiethLeavesTen(World world) throws Exception {
        assertThat(rowsOf(world, "FIRSTROWSET 20 ")).isEqualTo(10);
    }

    /** A start of none and a start of one both mean from the beginning. */
    @Test
    void aStartOfNoneOrOneMeansFromTheBeginning(World world) throws Exception {
        assertThat(rowsOf(world, "FIRSTROWSET 0 ")).isEqualTo(FACTS);
        assertThat(rowsOf(world, "FIRSTROWSET 1 ")).isEqualTo(FACTS);
    }

    /**
     * Ten rows from the sixth are ten rows. The limit counts the rows handed back, not the rows looked at,
     * so it has to be applied after the start and not before it.
     */
    @Test
    void tenFromTheSixthAreTenRows(World world) throws Exception {
        assertThat(rowsOf(world, "MAXROWS 10 FIRSTROWSET 6 ")).isEqualTo(10);
    }

    /** A limit of none hands back all of them. */
    @Test
    void aLimitOfNoneHandsBackAllOfThem(World world) throws Exception {
        assertThat(rowsOf(world, "MAXROWS 0 ")).isEqualTo(FACTS);
    }

    /** A limit larger than there are rows hands back the rows there are. */
    @Test
    void aLimitLargerThanTheRowsHandsBackTheRows(World world) throws Exception {
        assertThat(rowsOf(world, "MAXROWS 100 ")).isEqualTo(FACTS);
    }

    /** A limit below none is no limit at all, and is refused where it is written. */
    @Test
    void aLimitBelowNoneIsRefused(World world) {
        assertThatThrownBy(() -> rowsOf(world, "MAXROWS -1 ")).isInstanceOf(Exception.class);
    }
}
