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
package org.eclipse.daanse.olap.itests.provider.actions;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.action.DrillThroughActions;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.DrillThroughAction;
import org.eclipse.daanse.olap.api.element.MeasureGroup;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A drill-through offered on the cells of one measure group, as the {@code MeasureGroupMeasures(...)} target of
 * Analysis Services: one per group, each the default of its group, and a cell of the default measure Agent Amount
 * is offered Agent Details only.
 *
 * <pre>
 * Sales: Geo (Country > City); group Web: Web Amount; group Agent: Agent Amount (the default measure)
 * Web Details  default on Web   returns City, Web Amount
 * Agent Details  default on Agent   returns Country, Agent Amount, at most 5 rows
 * Cities            on every cell         returns City
 * DE > Berlin 1/10, Jena 2/20
 * </pre>
 */
class ADrillThroughOnTheCellsOfAGroupTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .measure("Web", "Web Amount", m -> { })
                    .measure("Agent", "Agent Amount", m -> { })
                    .defaultMeasure("Agent Amount")
                    .drillThrough("Web Details", a -> a.asDefault().onMeasureGroup("Web")
                            .returns("[Geo].[Geo].[City]", "[Measures].[Web Amount]"))
                    .drillThrough("Agent Details", a -> a.asDefault().onMeasureGroup("Agent").maximumRows(5)
                            .returns("[Geo].[Geo].[Country]", "[Measures].[Agent Amount]"))
                    .drillThrough("Cities", a -> a.returns("[Geo].[Geo].[City]")))
            .build(), store -> store
                    .fact("Sales").at("Geo", "DE", "Berlin").value("Web Amount", 1).value("Agent Amount", 10)
                    .add()
                    .fact("Sales").at("Geo", "DE", "Jena").value("Web Amount", 2).value("Agent Amount", 20)
                    .add()));

    private static Member measureOf(Cube cube, String group) {
        return cube.getMeasureGroups().stream().filter(g -> g.getName().equals(group)).map(MeasureGroup::getMeasures)
                .findFirst().orElseThrow().get(0);
    }

    private static List<String> names(List<DrillThroughAction> actions) {
        return actions.stream().map(DrillThroughAction::getName).toList();
    }

    @Test
    void aCellIsOfferedTheActionsOnItsGroupAndThoseOnEveryCell(World world) {
        Cube sales = world.cube("Sales");

        assertThat(names(DrillThroughActions.offeredOn(sales, measureOf(sales, "Web"))))
                .containsExactly("Web Details", "Cities");
        assertThat(names(DrillThroughActions.offeredOn(sales, measureOf(sales, "Agent"))))
                .containsExactly("Agent Details", "Cities");
        assertThat(names(DrillThroughActions.offeredOn(sales, null))).containsExactly("Cities");
    }

    @Test
    void eachGroupHasItsOwnDefaultAndTheCubeNoneOnEveryCell(World world) {
        Cube sales = world.cube("Sales");

        assertThat(DrillThroughActions.defaultFor(sales, measureOf(sales, "Web"))).get()
                .extracting(DrillThroughAction::getName).isEqualTo("Web Details");
        assertThat(DrillThroughActions.defaultFor(sales, measureOf(sales, "Agent"))).get()
                .extracting(DrillThroughAction::getName).isEqualTo("Agent Details");
        assertThat(DrillThroughActions.defaultFor(sales, null)).isEmpty();
        assertThat(sales.getDrillThroughActions().get(1).maximumRows()).hasValue(5);
        assertThat(sales.getDrillThroughActions().get(1).measureGroup()).hasValue("Agent");
    }

    /** A DRILLTHROUGH without a RETURN clause returns the columns of the default on the cell's group. */
    @Test
    void aDrillThroughWithoutReturnTakesTheDefaultOfTheCellsGroup(Connection connection) throws Exception {
        assertThat(columns(connection, "DRILLTHROUGH SELECT {[Measures].[Web Amount]} ON 0 FROM [Sales]"
                + " WHERE [Geo].[Geo].[DE]")).containsExactly("City", "Web Amount");
        assertThat(columns(connection, "DRILLTHROUGH SELECT {[Measures].[Agent Amount]} ON 0 FROM [Sales]"
                + " WHERE [Geo].[Geo].[DE]")).containsExactly("Country", "Agent Amount");
        // the default measure is Agent Amount: its group's default answers a query that names no measure
        assertThat(columns(connection, "DRILLTHROUGH SELECT FROM [Sales] WHERE [Geo].[Geo].[DE]"))
                .containsExactly("Country", "Agent Amount");
    }

    private static List<String> columns(Connection connection, String mdx) throws Exception {
        try (ResultSet rows = connection.createStatement().executeQuery(connection.parseStatement(mdx),
                Optional.empty(), null)) {
            ResultSetMetaData meta = rows.getMetaData();
            List<String> names = new ArrayList<>();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                names.add(meta.getColumnLabel(i));
            }
            return names;
        }
    }
}
