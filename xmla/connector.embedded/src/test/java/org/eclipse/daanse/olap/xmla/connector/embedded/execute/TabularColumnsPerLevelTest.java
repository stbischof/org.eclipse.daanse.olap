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
package org.eclipse.daanse.olap.xmla.connector.embedded.execute;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.XmlaWorld;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.model.xmla.Execute;
import org.eclipse.daanse.xmla.model.xmla.RowsetCell;
import org.eclipse.daanse.xmla.model.xmla.RowsetResult;
import org.eclipse.daanse.xmla.model.xmla.RowsetRow;
import org.eclipse.daanse.xmla.model.xmla.Statement;
import org.eclipse.daanse.xmla.model.xmla.XmlaFactory;
import org.junit.jupiter.api.Test;

/** The tabular answer has one member column per level from the root down to the deepest level on the rows. */
class TabularColumnsPerLevelTest {

    private static RowsetResult tabular(XmlaWorld xmla, String mdx) {
        XmlaFactory factory = XmlaFactory.eINSTANCE;
        Execute request = factory.createExecute();
        Statement statement = factory.createStatement();
        statement.setStatement(mdx);
        request.setCommand(statement);
        request.setProperties(factory.createProperties());
        request.getProperties().setPropertyList(factory.createPropertyList());
        request.getProperties().getPropertyList().setCatalog("Shop");
        request.getProperties().getPropertyList().setFormat("Tabular");
        return (RowsetResult) xmla.connector().execute(request, XmlaRequest.anonymous());
    }

    /** The catalog both tests ask. */
    private static CatalogDef shop() {
        return Olap.catalog("Shop").description("A shop's sales by place.")
                .cube("Sales", c -> c.description("What the shop sold, by country and city.")
                        .dimension("Geo", d -> d.description("Where a sale was made.")
                                .hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                        .measure("Amount", m -> m.description("The amount sold.")))
                .build();
    }

    /** The cells of a row by the level they stand for, the measure cells left out; a cell is named encoded. */
    private static Map<String, String> byLevel(RowsetResult result, RowsetRow row) {
        Map<String, String> fieldOf = new LinkedHashMap<>();
        result.getColumns().forEach(column -> fieldOf.put(column.getName(), column.getField()));
        Map<String, String> cells = new LinkedHashMap<>();
        for (RowsetCell cell : row.getCells()) {
            String field = fieldOf.getOrDefault(cell.getName(), cell.getName());
            if (field.contains("[Country]")) {
                cells.put("Country", cell.getValue());
            } else if (field.contains("[City]")) {
                cells.put("City", cell.getValue());
            }
        }
        return cells;
    }

    @Test
    void aDeeperMemberFillsItsAncestorsColumnAndAShallowerOneLeavesTheDeeperEmpty() {
        try (World world = World.of(shop(),
                store -> store.fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 1).add())) {
            RowsetResult result = tabular(XmlaWorld.of(world),
                    "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE], [Geo].[Geo].[DE].[Berlin]} ON 1 FROM [Sales]");
            List<RowsetRow> rows = result.getRows();

            assertThat(rows).hasSize(2);
            assertThat(result.getColumns()).as("one member column per level, then the cell")
                    .extracting(column -> column.getField()).anyMatch(f -> f.contains("[Country]"))
                    .anyMatch(f -> f.contains("[City]"));
            assertThat(byLevel(result, rows.get(0))).containsEntry("Country", "DE").doesNotContainEntry("City", "Berlin");
            assertThat(byLevel(result, rows.get(0)).get("City")).isNullOrEmpty();
            assertThat(byLevel(result, rows.get(1))).containsEntry("Country", "DE").containsEntry("City", "Berlin");
        }
    }

    /**
     * As Analysis Services: a column per level on the rows, none for the {@code (All)} level, also where the All
     * member stands on the rows; its row leaves the columns of the levels out.
     */
    @Test
    void theAllLevelHasNoColumn() {
        try (World world = World.of(shop(),
                store -> store.fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 1).add())) {
            RowsetResult below = tabular(XmlaWorld.of(world), "SELECT {[Measures].[Amount]} ON 0, "
                    + "{[Geo].[Geo].[DE], [Geo].[Geo].[DE].[Berlin]} ON 1 FROM [Sales]");
            assertThat(below.getColumns()).as("no column of the All level above the rows")
                    .extracting(column -> column.getField()).noneMatch(f -> f.contains("[(All)]"));
            RowsetResult all = tabular(XmlaWorld.of(world),
                    "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[All Geo], [Geo].[Geo].[DE]} ON 1 FROM [Sales]");
            assertThat(all.getColumns()).as("no column of the All level, also with the All member on the rows")
                    .extracting(column -> column.getField()).noneMatch(f -> f.contains("[(All)]"));
            assertThat(byLevel(all, all.getRows().get(0))).as("the All member's row").isEmpty();
        }
    }
}
