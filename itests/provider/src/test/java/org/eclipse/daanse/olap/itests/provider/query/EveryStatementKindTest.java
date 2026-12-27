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
package org.eclipse.daanse.olap.itests.provider.query;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.query.component.DmvQueryImpl;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Each kind of statement text reaches its target over a provider connection. */
class EveryStatementKindTest {

    static World world;
    static Connection connection;

    @BeforeAll
    static void open() {
        world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("City")))
                        .measure("Amount").drillThrough("Facts", true, "[Store].[Store].[City]", "[Measures].[Amount]"))
                .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 10).add()
                        .fact("Sales").at("Store", "Jena").value("Amount", 20).add());
        connection = world.connection();
    }

    @AfterAll
    static void close() {
        connection.close();
        world.close();
    }

    private static List<String> firstColumn(ResultSet rows) throws Exception {
        List<String> values = new ArrayList<>();
        while (rows.next()) {
            values.add(String.valueOf(rows.getObject(1)));
        }
        return values;
    }

    @Test
    void aTypicalClientSelectWithoutBracketsAroundTheCubeGivesAResult() {
        CellSet result = connection.createStatement().executeQuery("SELECT NON EMPTY {[Measures].[Amount]}"
                + " DIMENSION PROPERTIES PARENT_UNIQUE_NAME ON COLUMNS,"
                + " NON EMPTY [Store].[Store].[City].Members DIMENSION PROPERTIES PARENT_UNIQUE_NAME ON ROWS"
                + " FROM Sales CELL PROPERTIES VALUE, FORMATTED_VALUE, FORMAT_STRING, LANGUAGE");
        assertThat(result.getAxes()).hasSize(2);
        assertThat(result.getAxes().get(1).getPositions()).hasSize(2);
        assertThat(result.getCell(List.of(0, 1)).getValue()).isEqualTo(20.0);
    }

    @Test
    void aDrillThroughGivesTheRowsBehindTheCell() throws Exception {
        try (ResultSet rows = connection.createStatement().executeQuery(
                "DRILLTHROUGH SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Store].[Store].[Jena]",
                Optional.empty(), null)) {
            assertThat(firstColumn(rows)).containsExactly("Jena");
        }
    }

    @Test
    void anExplainGivesOneRowInTheColumnPlan() throws Exception {
        try (ResultSet plan = connection.createStatement().executeQuery(
                "EXPLAIN PLAN FOR SELECT {[Measures].[Amount]} ON 0 FROM [Sales]", Optional.empty(), new int[1])) {
            assertThat(plan.getMetaData().getColumnLabel(1)).isEqualTo("PLAN");
            assertThat(firstColumn(plan)).hasSize(1);
        }
    }

    /** The DMV way, not the MDX parser: the text becomes a DMV query that the rowsets of XMLA answer. */
    @Test
    void aDmvGoesTheDmvWay() {
        assertThat(connection.parseStatement("SELECT * FROM $SYSTEM.MDSCHEMA_CUBES"))
                .isInstanceOf(DmvQueryImpl.class);
    }
}
