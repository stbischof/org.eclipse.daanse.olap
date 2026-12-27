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
package org.eclipse.daanse.olap.itests.common.profile;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.ResultSet;
import java.util.Optional;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/** EXPLAIN PLAN FOR answers one row with one text column PLAN: a head per axis and the compiled calcs below. */
class ExplainPlanTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 1).add()
                    .fact("Sales").at("Store", "Jena").value("Amount", 2).add()
                    .fact("Sales").at("Store", "Leipzig").value("Amount", 3).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    @Test
    void thePlanIsOneRowWithOneColumnAndAHeadPerAxis() throws Exception {
        Connection connection = SHOP.connection();
        try (ResultSet plan = connection.createStatement().executeQuery(
                "EXPLAIN PLAN FOR SELECT {[Measures].[Amount]} ON 0, Filter([Store].[Store].[City].Members,"
                        + " [Measures].[Amount] > 1) ON 1 FROM [Sales]", Optional.empty(), new int[1])) {
            assertThat(plan.getMetaData().getColumnCount()).isEqualTo(1);
            assertThat(plan.getMetaData().getColumnLabel(1)).isEqualTo("PLAN");
            assertThat(plan.next()).isTrue();
            String text = String.valueOf(plan.getObject(1));
            assertThat(text).contains("Axis (COLUMNS):").contains("Axis (ROWS):");
            assertThat(text).contains("type=").contains("resultStyle=");
            assertThat(text.lines().anyMatch(line -> line.startsWith("    "))).as("children indented").isTrue();
            assertThat(plan.next()).isFalse();
        } finally {
            connection.close();
        }
    }
}
