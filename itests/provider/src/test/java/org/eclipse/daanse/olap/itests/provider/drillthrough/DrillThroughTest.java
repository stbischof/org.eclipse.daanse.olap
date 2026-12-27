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
package org.eclipse.daanse.olap.itests.provider.drillthrough;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.DrillThroughRows;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.MetadataAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The rows behind a cell come from the store, through the cell and through a DRILLTHROUGH statement.
 *
 * <pre>
 * Store            Amount   facts
 * ├─ DE              35
 * │  ├─ Berlin       15     10, 5
 * │  └─ Jena         20     20
 * └─ FR              40
 *    └─ Paris        40     40
 * Double = Amount * 2; action Facts returns [Store].[Store].[City] and [Measures].[Amount]
 * </pre>
 */
class DrillThroughTest {

    static final String GERMANY = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Store].[DE]";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .measure("Amount")
                    .calculatedMember("Double", "[Measures].[Amount] * 2")
                    .calculatedMember("Nested", "[Measures].[Double] + 1")
                    .calculatedMember("Elsewhere",
                            "([Measures].[Amount], [Store].[Store].CurrentMember.PrevMember)")
                    .calculatedMember("OverASet", "Sum({[Store].[DE]}, [Measures].[Amount])")
                    .drillThrough("Facts", true, "[Store].[Store].[City]", "[Measures].[Amount]"))
            .build(), store -> store
                    .fact("Sales").at("Store", "DE", "Berlin").value("Amount", 10).add()
                    .fact("Sales").at("Store", "DE", "Berlin").value("Amount", 5).add()
                    .fact("Sales").at("Store", "DE", "Jena").value("Amount", 20).add()
                    .fact("Sales").at("Store", "FR", "Paris").value("Amount", 40).add()));

    static Cell onlyCell(Connection connection, String mdx) {
        return connection.execute(connection.parseQuery(mdx)).getCell(new int[] { 0 });
    }

    @Test
    void aCellShowsTheFactsBehindItInTheColumnsOfTheDefaultAction(Connection connection) {
        Cell germany = onlyCell(connection, GERMANY);
        List<String> rows = new ArrayList<>();

        try (DrillThroughRows facts = germany.drillThroughInternal(0, 0, List.of(), false, null)) {
            assertThat(facts.getColumnNames()).containsExactly("Store", "Amount");
            while (facts.next()) {
                rows.add(facts.getValue(0) + "=" + facts.getValue(1));
            }
        }

        assertThat(germany.canDrillThrough()).isTrue();
        assertThat(germany.getDrillThroughCount()).isEqualTo(3);
        assertThat(rows).containsExactly("Berlin=10", "Berlin=5", "Jena=20");
    }

    /**
     * A measure worked out from a stored one by arithmetic stands for the same facts, so the rows behind it
     * are those of the stored measure. Doubling every amount does not change which facts were added up.
     */
    @Test
    void aCellOfAMeasureThatOnlyCombinesStoredOnesShowsTheirFacts(Connection connection) {
        Cell doubled = onlyCell(connection, "SELECT {[Measures].[Double]} ON 0 FROM [Sales]");

        assertThat(doubled.canDrillThrough()).isTrue();
        assertThat(doubled.getDrillThroughCount())
                .isEqualTo(onlyCell(connection, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]")
                        .getDrillThroughCount());
    }

    /** A formula over such a formula is still only arithmetic over the stored measure. */
    @Test
    void aFormulaOverSuchAFormulaStillNamesThoseFacts(Connection connection) {
        assertThat(onlyCell(connection, "SELECT {[Measures].[Nested]} ON 0 FROM [Sales]").canDrillThrough())
                .isTrue();
    }

    /**
     * A formula that reads another member's cell no longer stands for the facts of this one, and a formula
     * that adds up over a set of its own says nothing about which facts the cell was built from. Neither
     * names rows.
     */
    @Test
    void aFormulaThatDoesMoreThanCombineNamesNoRows(Connection connection) {
        assertThat(onlyCell(connection, "SELECT {[Measures].[Elsewhere]} ON 0 FROM [Sales]").canDrillThrough())
                .isFalse();
        assertThat(onlyCell(connection, "SELECT {[Measures].[OverASet]} ON 0 FROM [Sales]").canDrillThrough())
                .isFalse();
    }

    /** The rows themselves are the same rows, not only as many. */
    @Test
    void thoseRowsAreTheRowsOfTheStoredMeasure(Connection connection) {
        assertThat(rowsOf(onlyCell(connection, "SELECT {[Measures].[Double]} ON 0 FROM [Sales]")))
                .isEqualTo(rowsOf(onlyCell(connection, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]")));
    }

    private static List<String> rowsOf(Cell cell) {
        List<String> rows = new ArrayList<>();
        try (DrillThroughRows facts = cell.drillThroughInternal(0, 0, List.of(), false, null)) {
            while (facts.next()) {
                rows.add(facts.getValue(0) + "=" + facts.getValue(1));
            }
        }
        return rows;
    }

    @Test
    void theDrillThroughStatementReadsTheSameRowsThroughJdbcUpToMaxRows(Connection connection) throws Exception {
        try (ResultSet rows = connection.createStatement().executeQuery(
                connection.parseStatement("DRILLTHROUGH MAXROWS 2 " + GERMANY), Optional.empty(), null)) {
            assertThat(rows.getMetaData().getColumnCount()).isEqualTo(2);
            assertThat(rows.next()).isTrue();
            // The column carries the name of the field the action names, which is the level City.
            assertThat(rows.getString("City")).isEqualTo("Berlin");
            assertThat(rows.getDouble(2)).isEqualTo(10.0);
            assertThat(rows.next()).isTrue();
            assertThat(rows.next()).isFalse();
        }
    }

    @Test
    void theCubeNamesTheDefaultActionAndWhatItReturns(World world) {
        MetadataAssert.thatCube(world, "Sales")
                .hasDrillThroughActions("Facts")
                .hasDefaultDrillThroughReturning("[Store].[Store].[City]", "[Measures].[Amount]");
    }
}
