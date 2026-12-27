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
import org.eclipse.daanse.olap.metadata.relational.PhysicalColumnDef;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.eclipse.daanse.olap.metadata.relational.TableDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * A level whose name column is its key column has no name apart from its key, as Analysis Services shows an attribute
 * whose NameColumn repeats its KeyColumn: one column, of the key's type. The ferries over the Danube in Bavaria, their
 * fare and their river kilometre.
 */
class ANameReadFromTheKeyColumnIsTheKeyTest {

    private static final TableDef FERRIES = new TableDef("ferry", null, TableDef.Kind.TABLE, null);

    private static final World DANUBE = World.of(Olap.catalog("Danube").cube("Crossings", c -> c
            .dimension("Ferry", d -> d.hierarchy(h -> h.allMember("All Ferries").rows(RelationalSource.Table.of(FERRIES),
                    column("ferry_id", ValueKind.INTEGER))
                    .level("Kilometre", l -> l.columns(new LevelColumns(List.of(column("river_km", ValueKind.INTEGER)),
                            column("river_km", ValueKind.INTEGER), null, null, List.of(), null)))
                    .level("Landing", l -> l.uniqueMembers().columns(new LevelColumns(
                            List.of(column("landing", ValueKind.STRING)), column("landing", ValueKind.STRING), null,
                            null, List.of(), null)))))
            .measure("Cars")).build(), store -> {
                store.members("Ferry").add(2321, "Mariaposching").add(2254, "Niederalteich");
            });

    private static PhysicalColumnDef column(String name, ValueKind type) {
        return new PhysicalColumnDef(name, FERRIES, type, null, null, false);
    }

    @AfterAll
    static void close() {
        DANUBE.close();
    }

    private static CubeTable ferry() {
        return CubeTables.of(DANUBE.reader(), DANUBE.cube("Crossings"), TableView.DIMENSION_TABLES).table("Ferry")
                .orElseThrow();
    }

    @Test
    void theNameIsTheKeyInTheKeysType() {
        assertThat(ferry().columns()).extracting(TableColumn::name).containsExactly("Kilometre", "Landing");
        assertThat(ferry().column("Kilometre").orElseThrow().type()).isEqualTo(Property.Datatype.TYPE_INTEGER);
        assertThat(ferry().column("Landing").orElseThrow().type()).isEqualTo(Property.Datatype.TYPE_STRING);
    }
}
