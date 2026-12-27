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
package org.eclipse.daanse.olap.itests.common.tabular;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.util.List;
import java.util.Optional;

import org.assertj.core.groups.Tuple;
import org.eclipse.daanse.olap.api.tabular.ColumnKind;
import org.eclipse.daanse.olap.api.tabular.CubeTable;
import org.eclipse.daanse.olap.api.tabular.CubeTables;
import org.eclipse.daanse.olap.api.tabular.TableColumn;
import org.eclipse.daanse.olap.api.tabular.TableRelationship;
import org.eclipse.daanse.olap.api.tabular.TableView;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.metadata.relational.LevelColumns;
import org.eclipse.daanse.olap.metadata.relational.PhysicalColumnDef;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.eclipse.daanse.olap.metadata.relational.TableDef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * In the view of member classes a reference leads to what identifies the member it names, not to its name: there is a
 * Lichtenau in the district of Mittelsachsen and one in the district of Ansbach. The bakeries know their town by its
 * number; the mills only by its name, which the district makes unique.
 */
class AReferenceTargetsWhatIdentifiesTheMemberTest {

    private static final TableDef BAKERIES = new TableDef("bakery", null, TableDef.Kind.TABLE, null);

    private static final World BREAD = World.of(Olap.catalog("Bread").cube("Loaves", c -> c
            .dimension("Bakery", d -> d.hierarchy(h -> h.allMember("All Bakeries")
                    .rows(RelationalSource.Table.of(BAKERIES), column("bakery_id", ValueKind.INTEGER))
                    .level("District", l -> l.columns(LevelColumns.of(column("district", ValueKind.STRING))))
                    .level("Town", l -> l.uniqueMembers().columns(new LevelColumns(
                            List.of(column("town_id", ValueKind.INTEGER)), column("town", ValueKind.STRING), null,
                            null, List.of(), null)))
                    .level("Bakery", l -> l.uniqueMembers().columns(new LevelColumns(
                            List.of(column("bakery_id", ValueKind.INTEGER)), column("bakery_name", ValueKind.STRING),
                            null, null, List.of(), null)))))
            .dimension("Mill", d -> d.hierarchy(h -> h.allMember("All Mills").level("District").level("Town")
                    .level("Mill")))
            .measure("Loaves"))
            .build(), store -> {
                store.members("Bakery").addPath(MemberSpec.of("Mittelsachsen"), MemberSpec.of(1, "Lichtenau"),
                        MemberSpec.of(11, "Bäckerei am Markt"));
                store.members("Bakery").addPath(MemberSpec.of("Ansbach"), MemberSpec.of(2, "Lichtenau"),
                        MemberSpec.of(21, "Backhaus an der Fränkischen Rezat"));
                store.fact("Loaves").at("Bakery", "Mittelsachsen", 1, 11)
                        .at("Mill", "Mittelsachsen", "Lichtenau", "Mühle Ottendorf").value("Loaves", 300).add();
                store.fact("Loaves").at("Bakery", "Ansbach", 2, 21)
                        .at("Mill", "Ansbach", "Lichtenau", "Rezatmühle").value("Loaves", 120).add();
            });

    private static PhysicalColumnDef column(String name, ValueKind type) {
        return new PhysicalColumnDef(name, BAKERIES, type, null, null, true);
    }

    @AfterAll
    static void close() {
        BREAD.close();
    }

    private static CubeTables tables() {
        return CubeTables.of(BREAD.reader(), BREAD.cube("Loaves"), TableView.CLASS_TABLES);
    }

    private static CubeTable table(String name) {
        return tables().table(name).orElseThrow(() -> new AssertionError("no table " + name));
    }

    @Test
    void aReferenceToATownKnownByItsNumberLeadsToItsNumber() {
        assertThat(table("Bakery").columns()).extracting(TableColumn::name, TableColumn::kind, TableColumn::hidden)
                .containsExactly(tuple("Key0", ColumnKind.KEY, true), tuple("Bakery", ColumnKind.NAME, false),
                        tuple("Town", ColumnKind.NAME, false), tuple("Town.Key0", ColumnKind.KEY, true));
        assertThat(table("Town (Bakery)").key()).containsExactly("Key0");
        assertThat(relationship("Bakery")).isEqualTo(tuple("Bakery", Optional.of("Town.Key0"), "Town (Bakery)",
                "Key0"));
    }

    @Test
    void aReferenceToATownKnownByItsNameAloneLeadsToItsUniqueName() {
        assertThat(table("Mill").columns()).extracting(TableColumn::name).containsExactly("Mill", "UniqueName",
                "Town", "Town.UniqueName");
        assertThat(table("Town (Mill)").key()).containsExactly("UniqueName");
        assertThat(relationship("Mill")).isEqualTo(tuple("Mill", Optional.of("Town.UniqueName"), "Town (Mill)",
                "UniqueName"));
    }

    @Test
    void aReferenceToAClassKnownByItsNameLeadsToItsName() {
        assertThat(relationship("Town (Bakery)")).isEqualTo(tuple("Town (Bakery)", Optional.of("District"),
                "District (Bakery)", "District"));
    }

    @Test
    void aGroupLeadsToWhatIdentifiesTheMembersOfItsGranularity() {
        assertThat(relationship("Loaves").toList()).isEqualTo(List.of("Loaves", Optional.empty(), "Bakery", "Key0"));
        assertThat(tables().relationships()).filteredOn(r -> r.fromTable().equals("Loaves"))
                .extracting(TableRelationship::toTable, TableRelationship::toColumn)
                .containsExactly(tuple("Bakery", "Key0"), tuple("Mill", "UniqueName"));
    }

    private static Tuple relationship(String from) {
        TableRelationship found = tables().relationships().stream().filter(r -> r.fromTable().equals(from))
                .findFirst().orElseThrow(() -> new AssertionError("no relationship from " + from));
        return tuple(found.fromTable(), found.fromColumn(), found.toTable(), found.toColumn());
    }
}
