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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.common.result;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.ListIterator;
import java.util.Set;

import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.CellSetAxis;
import org.eclipse.daanse.olap.api.result.IAxis;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.api.result.Property;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/** The axes of a cell set and what its metadata says about them and about the cells. */
class CellSetAxesAndMetaDataTest {

    private static World shop() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("A", d -> d.hierarchy(h -> h.allMember("All A").level("A")))
                .dimension("B", d -> d.hierarchy(h -> h.allMember("All B").level("B")))
                .dimension("C", d -> d.hierarchy(h -> h.allMember("All C").level("C")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("A", "a1").at("B", "b1").at("C", "c1").value("Amount", 1).add()
                        .fact("Sales").at("A", "a2").at("B", "b2").at("C", "c1").value("Amount", 2).add()
                        .fact("Sales").at("A", "a3").at("B", "b1").at("C", "c2").value("Amount", 4).add());
    }

    private static List<String> names(List<Position> positions) {
        return positions.stream().map(position -> position.get(0).getName()).toList();
    }

    @Test
    void eachAxisAnswersForItsOwnOrdinalAndKeepsItsPositionsInOrder() {
        try (World world = shop()) {
            CellSet cells = world.connection().createStatement().executeQuery(
                    "SELECT [A].[A].[A].Members ON 0, [B].[B].[B].Members ON 1 FROM [Sales] WHERE [C].[C].[c1]");
            CellSetAxis columns = cells.getAxes().get(0);
            CellSetAxis rows = cells.getAxes().get(1);
            CellSetAxis filter = cells.getFilterAxis();

            assertThat(columns.getAxisOrdinal()).isEqualTo(IAxis.COLUMNS);
            assertThat(rows.getAxisOrdinal()).isEqualTo(IAxis.ROWS);
            assertThat(filter.getAxisOrdinal()).isEqualTo(IAxis.FILTER);
            assertThat(filter.getAxisMetaData()).isSameAs(cells.getMetaData().getFilterAxisMetaData());
            assertThat(rows.getAxisMetaData()).isSameAs(cells.getMetaData().getAxesMetaData().get(1));

            assertThat(names(columns.getPositions())).containsExactly("a1", "a2", "a3");
            assertThat(columns.getPositionCount()).isEqualTo(3);
            List<String> iterated = new ArrayList<>();
            for (ListIterator<Position> it = rows.iterator(); it.hasNext();) {
                iterated.add(it.next().get(0).getName());
            }
            assertThat(iterated).containsExactly("b1", "b2");

            cells.close();
            assertThat(columns.getPositions().size()).describedAs("the size after the execution ended").isEqualTo(3);
        }
    }

    @Test
    void theMetaDataNamesTheAskedCellPropertiesTheAxesAndTheCube() {
        try (World world = shop()) {
            CellSet asked = world.connection().createStatement().executeQuery(
                    "SELECT [A].[A].[A].Members ON 0 FROM [Sales] CELL PROPERTIES VALUE, FORE_COLOR, CELL_ORDINAL");
            Set<String> wanted = Set.of("VALUE", "FORE_COLOR", "CELL_ORDINAL");
            List<String> inStandardOrder = Arrays.stream(Property.StandardCellProperty.values())
                    .map(Property::getName).filter(wanted::contains).toList();

            assertThat(asked.getMetaData().getCellProperties().stream().map(Property::getName).toList())
                    .isEqualTo(inStandardOrder);
            assertThat(asked.getMetaData().getAxesMetaData()).hasSize(1);
            assertThat(asked.getMetaData().getCube().getName()).isEqualTo("Sales");

            CellSet plain = world.connection().createStatement().executeQuery(
                    "SELECT [A].[A].[A].Members ON 0, [B].[B].[B].Members ON 1 FROM [Sales]");
            // without CELL PROPERTIES nothing is named
            assertThat(plain.getMetaData().getCellProperties()).isEmpty();
            assertThat(plain.getMetaData().getAxesMetaData()).hasSize(2);
        }
    }

    /** An extension beyond the olap4j standard set (DRILLTHROUGH_COUNT) follows the standard properties. */
    @Test
    void theExtensionsFollowTheStandardProperties() {
        try (World world = shop()) {
            CellSet asked = world.connection().createStatement().executeQuery(
                    "SELECT [A].[A].[A].Members ON 0 FROM [Sales] CELL PROPERTIES DRILLTHROUGH_COUNT, LANGUAGE, VALUE");
            assertThat(asked.getMetaData().getCellProperties().stream().map(Property::getName).toList())
                    .containsExactly("VALUE", "LANGUAGE", "DRILLTHROUGH_COUNT");
        }
    }
}
