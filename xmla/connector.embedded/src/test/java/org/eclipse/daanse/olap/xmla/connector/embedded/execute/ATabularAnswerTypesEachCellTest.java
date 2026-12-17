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
 */
package org.eclipse.daanse.olap.xmla.connector.embedded.execute;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.XmlaWorld;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.model.xmla.Execute;
import org.eclipse.daanse.xmla.model.xmla.RowsetCell;
import org.eclipse.daanse.xmla.model.xmla.RowsetColumn;
import org.eclipse.daanse.xmla.model.xmla.RowsetResult;
import org.eclipse.daanse.xmla.model.xmla.RowsetRow;
import org.eclipse.daanse.xmla.model.xmla.Statement;
import org.eclipse.daanse.xmla.model.xmla.XmlaFactory;
import org.junit.jupiter.api.Test;

/**
 * An MDX answer in the tabular format declares its measure columns without a type, each cell naming the type of its
 * value as Analysis Services does: a whole number {@code xsd:int}, a double {@code xsd:double}, a text none; its member
 * columns are text, and the All level has none, its row leaving the column out. The ferry crossings of the Weser.
 */
class ATabularAnswerTypesEachCellTest {

    private static RowsetResult tabular(XmlaWorld xmla, String mdx) {
        XmlaFactory factory = XmlaFactory.eINSTANCE;
        Execute request = factory.createExecute();
        Statement statement = factory.createStatement();
        statement.setStatement(mdx);
        request.setCommand(statement);
        request.setProperties(factory.createProperties());
        request.getProperties().setPropertyList(factory.createPropertyList());
        request.getProperties().getPropertyList().setCatalog("Weser Ferries");
        request.getProperties().getPropertyList().setFormat("Tabular");
        return (RowsetResult) xmla.connector().execute(request, XmlaRequest.anonymous());
    }

    /** Of each column by its field, the cell of the row; absent where the row leaves it out. */
    private static Map<String, RowsetCell> cells(RowsetResult result, RowsetRow row) {
        Map<String, String> fieldOf = new LinkedHashMap<>();
        result.getColumns().forEach(column -> fieldOf.put(column.getName(), column.getField()));
        Map<String, RowsetCell> cells = new LinkedHashMap<>();
        for (RowsetCell cell : row.getCells()) {
            cells.put(fieldOf.get(cell.getName()), cell);
        }
        return cells;
    }

    @Test
    void measureColumnsAreUntypedAndEachCellNamesItsType() {
        try (World world = World.of(Olap.catalog("Weser Ferries").cube("Crossings", c -> c
                .dimension("Ferry", d -> d.hierarchy(h -> h.allMember("All Ferries").level("Ferry")))
                .measure("Cars", m -> m.kind(ValueKind.INTEGER))
                .measure("Trips", m -> m.aggregator(AggregatorDef.Standard.COUNT))
                .measure("Hours", m -> m.kind(ValueKind.NUMERIC))).build(), store -> {
                    store.fact("Crossings").at("Ferry", "Fähre Blexen").value("Cars", 40).value("Trips", 1)
                            .value("Hours", 1.25).add();
                    store.fact("Crossings").at("Ferry", "Fähre Sandstedt").value("Cars", 12).value("Trips", 1)
                            .value("Hours", 0.5).add();
                })) {
            RowsetResult result = tabular(XmlaWorld.of(world), "WITH MEMBER [Measures].[Note] AS \"busy\" "
                    + "SELECT {[Measures].[Cars], [Measures].[Trips], [Measures].[Hours], [Measures].[Note]} ON 0, "
                    + "[Ferry].[Ferry].Members ON 1 FROM [Crossings]");

            Map<String, RowsetColumn> columns = new LinkedHashMap<>();
            result.getColumns().forEach(column -> columns.put(column.getField(), column));
            assertThat(columns.keySet()).as("a column of the Ferry level, none of the All level, then the measures")
                    .containsExactly("[Ferry].[Ferry].[Ferry].[MEMBER_CAPTION]", "[Measures].[Cars]",
                            "[Measures].[Trips]", "[Measures].[Hours]", "[Measures].[Note]");
            assertThat(columns.get("[Ferry].[Ferry].[Ferry].[MEMBER_CAPTION]").getXsdType()).isEqualTo("xsd:string");
            assertThat(columns.values().stream().skip(1).map(RowsetColumn::getXsdType).toList()).containsOnlyNulls();

            List<RowsetRow> rows = result.getRows();
            assertThat(rows).hasSize(3);
            assertThat(cells(result, rows.get(0))).as("the All member's row leaves the Ferry column out")
                    .doesNotContainKey("[Ferry].[Ferry].[Ferry].[MEMBER_CAPTION]");
            Map<String, RowsetCell> blexen = cells(result, rows.get(1));
            assertThat(blexen.get("[Ferry].[Ferry].[Ferry].[MEMBER_CAPTION]").getXsiType()).isNull();
            assertThat(blexen.get("[Measures].[Cars]").getXsiType()).isEqualTo("xsd:int");
            assertThat(blexen.get("[Measures].[Trips]").getXsiType()).isEqualTo("xsd:int");
            assertThat(blexen.get("[Measures].[Hours]").getXsiType()).isEqualTo("xsd:double");
            assertThat(blexen.get("[Measures].[Note]").getXsiType()).isNull();
            assertThat(blexen.get("[Measures].[Note]").getValue()).isEqualTo("busy");
        }
    }
}
