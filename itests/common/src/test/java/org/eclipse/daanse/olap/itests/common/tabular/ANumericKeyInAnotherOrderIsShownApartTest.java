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
package org.eclipse.daanse.olap.itests.common.tabular;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.api.tabular.CubeTable;
import org.eclipse.daanse.olap.api.tabular.CubeTables;
import org.eclipse.daanse.olap.api.tabular.TableColumn;
import org.eclipse.daanse.olap.api.tabular.TableView;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.metadata.relational.LevelColumns;
import org.eclipse.daanse.olap.metadata.relational.OrderedColumnDef;
import org.eclipse.daanse.olap.metadata.relational.PhysicalColumnDef;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.eclipse.daanse.olap.metadata.relational.TableDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * A numeric key that is the members' name but not their order is shown apart from the name, as Analysis Services
 * shows an attribute ordered by its name; in its own order it is the name: the weeks and years of the cucumber harvest
 * in the Spreewald.
 */
class ANumericKeyInAnotherOrderIsShownApartTest {

    private static final TableDef WEEKS = new TableDef("week", null, TableDef.Kind.TABLE, null);

    private static final World HARVEST = World.of(Olap.catalog("Harvest").cube("Cucumbers", c -> c
            .dimension("Week", d -> d.hierarchy(h -> h.allMember("All Weeks").rows(RelationalSource.Table.of(WEEKS),
                    column("week_no", ValueKind.INTEGER))
                    .level("Year", l -> l.columns(LevelColumns.of(column("harvest_year", ValueKind.INTEGER))))
                    .level("Week", l -> l.uniqueMembers().columns(new LevelColumns(
                            List.of(column("week_no", ValueKind.INTEGER)), null, null,
                            null, List.of(OrderedColumnDef.ascending(column("week_label", ValueKind.STRING))), null)))))
            .measure("Tonnes")).build(), store -> {
                store.members("Week").add(2026, 27).add(2026, 28);
            });

    private static PhysicalColumnDef column(String name, ValueKind type) {
        return new PhysicalColumnDef(name, WEEKS, type, null, null, false);
    }

    @AfterAll
    static void close() {
        HARVEST.close();
    }

    private static CubeTable week() {
        return CubeTables.of(HARVEST.reader(), HARVEST.cube("Cucumbers"), TableView.DIMENSION_TABLES).table("Week")
                .orElseThrow();
    }

    @Test
    void aNumericKeyOrderedByAnotherColumnIsShownApartAndOrdersNothing() {
        assertThat(week().columns()).extracting(TableColumn::name).containsExactly("Year", "Week.Key0", "Week");
        TableColumn name = week().column("Week").orElseThrow();
        assertThat(name.type()).isEqualTo(Property.Datatype.TYPE_STRING);
        assertThat(name.groupBy()).containsExactly("Week.Key0");
        assertThat(name.orderBy()).as("the order is not the key's").isEmpty();
    }

    @Test
    void aNumericKeyInItsOwnOrderIsTheName() {
        TableColumn year = week().column("Year").orElseThrow();
        assertThat(year.type()).isEqualTo(Property.Datatype.TYPE_INTEGER);
        assertThat(week().column("Year.Key0")).isEmpty();
    }
}
