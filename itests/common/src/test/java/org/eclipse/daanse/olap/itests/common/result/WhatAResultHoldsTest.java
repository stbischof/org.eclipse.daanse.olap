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
package org.eclipse.daanse.olap.itests.common.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.IAxis;
import org.eclipse.daanse.olap.exceptions.ResourceLimitExceededException;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * What a cell set holds: its axes, its cells and their state, and where it stops.
 *
 * <pre>
 * Sales: Geo (All Geo) > Country DE 10.5, FR 20;  Year (All) > 2023, 2024;  A, B, C (All) > x each;  Amount
 * </pre>
 */
class WhatAResultHoldsTest {

    private static World shop() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .dimension("A", d -> d.hierarchy(h -> h.allMember("All A").level("A")))
                .dimension("B", d -> d.hierarchy(h -> h.allMember("All B").level("B")))
                .dimension("C", d -> d.hierarchy(h -> h.allMember("All C").level("C")))
                .measure("Amount", m -> m.formatString("#,##0.00"))).build(), store -> store
                        .fact("Sales").at("Geo", "DE").at("Year", "2023").at("A", "x").at("B", "x").at("C", "x").value("Amount", 10.5).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2024").at("A", "x").at("B", "x").at("C", "x").value("Amount", 20).add());
    }

    private static CellSet run(World world, String mdx) {
        return world.connection().createStatement().executeQuery(mdx);
    }

    @Test
    void aCellSetHasOneAxisPerQueryAxisAndAFilterAxisBeside() {
        try (World world = shop()) {
            CellSet oneAxis = run(world, "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE ([Geo].[Geo].[DE], [Year].[Year].[2023])");
            assertThat(oneAxis.getAxes()).hasSize(1);
            assertThat(oneAxis.getFilterAxis()).isNotNull();
            assertThat(oneAxis.getFilterAxis().getAxisOrdinal().isFilter()).isTrue();
            assertThat(oneAxis.getCell(List.of(0)).getValue()).isEqualTo(10.5);
        }
    }

    @ParameterizedTest
    @CsvSource({ "-1, true", "0, false", "1, false", "2, false", "3, false", "4, false" })
    void anAxisOrdinalNamesItsAxis(int ordinal, boolean filter) {
        IAxis axis = IAxis.Factory.forOrdinal(ordinal);
        assertThat(axis.axisOrdinal()).isEqualTo(ordinal);
        assertThat(axis.isFilter()).isEqualTo(filter);
    }


    @Test
    void anEmptyCellIsNullAndEveryCellKnowsItsOrdinal() {
        try (World world = shop()) {
            CellSet cells = run(world, "SELECT [Geo].[Geo].[Country].Members ON 0, [Year].[Year].[Year].Members ON 1 FROM [Sales]");
            Cell empty = cells.getCell(List.of(1, 0));
            assertThat(empty.isNull()).isTrue();
            assertThat(empty.getValue()).isNull();
            assertThat(cells.getCell(List.of(1, 1)).getPropertyValue("CELL_ORDINAL")).as("the first axis runs fastest").isEqualTo(3);
        }
    }


    /**
     * ACTION_TYPE says MDACTION_TYPE_DRILLTHROUGH (0x100) only on a cell that can be drilled through, and
     * DRILLTHROUGH_COUNT is the number of its rows there and -1 elsewhere.
     */
    @Test
    void aDrillableCellSaysSoAndCountsItsRows() {
        try (World world = shop()) {
            // a constant names no fact behind it (a formula over a stored measure drills to its rows)
            CellSet cells = run(world, "WITH MEMBER [Measures].[One] AS '1'"
                    + " SELECT {[Measures].[Amount], [Measures].[One]} ON 0 FROM [Sales]");
            Cell stored = cells.getCell(List.of(0));
            Cell calculated = cells.getCell(List.of(1));
            assertThat(stored.canDrillThrough()).isTrue();
            assertThat(((Number) stored.getPropertyValue("ACTION_TYPE")).intValue()).isEqualTo(0x100);
            assertThat(((Number) stored.getPropertyValue("DRILLTHROUGH_COUNT")).intValue()).isEqualTo(2);
            assertThat(calculated.canDrillThrough()).isFalse();
            assertThat(((Number) calculated.getPropertyValue("ACTION_TYPE")).intValue()).isZero();
            assertThat(((Number) calculated.getPropertyValue("DRILLTHROUGH_COUNT")).intValue()).isEqualTo(-1);
        }
    }

    /**
     * The properties of a cell: VALUE and FORMATTED_VALUE, the FORMAT_STRING of its measure, FONT_FLAGS and
     * SOLVE_ORDER 0, BACK_COLOR and FORE_COLOR from the NAME=value sections of the format string, none without.
     */
    @Test
    void aCellAnswersItsPropertiesFromItsValueAndItsFormatString() {
        try (World world = shop()) {
            CellSet cells = run(world, "WITH MEMBER [Measures].[Coloured] AS '[Measures].[Amount]',"
                    + " FORMAT_STRING = '#,##0.0;BACK_COLOR=255;FORE_COLOR=65280'"
                    + " SELECT {[Measures].[Amount], [Measures].[Coloured]} ON 0 FROM [Sales]"
                    + " WHERE [Geo].[Geo].[DE]");
            Cell amount = cells.getCell(List.of(0));
            assertThat(((Number) amount.getPropertyValue("VALUE")).doubleValue()).isEqualTo(10.5);
            assertThat(amount.getPropertyValue("FORMATTED_VALUE")).isEqualTo("10.50");
            assertThat(amount.getPropertyValue("FORMAT_STRING")).isEqualTo("#,##0.00");
            assertThat(((Number) amount.getPropertyValue("FONT_FLAGS")).intValue()).isZero();
            assertThat(((Number) amount.getPropertyValue("SOLVE_ORDER")).intValue()).isZero();
            Cell coloured = cells.getCell(List.of(1));
            // the colours are sections NAME=value of the format string (Analysis Services reads them from the
            // calculated member properties BACK_COLOR and FORE_COLOR)
            assertThat(coloured.getPropertyValue("BACK_COLOR")).isEqualTo("255");
            assertThat(coloured.getPropertyValue("FORE_COLOR")).isEqualTo("65280");
            assertThat(amount.getPropertyValue("BACK_COLOR")).isNull();
        }
    }



    @Test
    void aCrossJoinOverTheResultLimitFailsNamingSizeAndLimit() {
        assertThat(new ResourceLimitExceededException(5, 3).getMessage()).isEqualTo("Size of CrossJoin result (5) exceeded limit (3)");
        assertThat(new ResourceLimitExceededException(3).getMessage()).isEqualTo("Number of members to be read exceeded limit (3)");
        try (World world = shop().config("resultLimit", 2)) {
            assertThatThrownBy(() -> run(world, "SELECT CrossJoin([Geo].[Geo].[Country].Members, [Year].[Year].[Year].Members) ON 0 FROM [Sales]"))
                    .hasStackTraceContaining("Size of CrossJoin result (4) exceeded limit (2)");
            // the iterating form under Count: the whole size, not the count at which collecting it stopped (3)
            assertThatThrownBy(() -> run(world, "WITH MEMBER [Measures].[N] AS Count(CrossJoin([Geo].[Geo].[Country].Members,"
                    + " [Year].[Year].[Year].Members)) SELECT {[Measures].[N]} ON 0 FROM [Sales]"))
                    .hasStackTraceContaining("Size of CrossJoin result (4) exceeded limit (2)");
        }
    }

    /** A coordinate with the wrong number of axes is refused with a message. */
    @Test
    void aCoordinateWithTheWrongNumberOfAxesIsRefused() {
        try (World world = shop()) {
            CellSet cells = run(world, "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[FR]} ON 1 FROM [Sales]");
            assertThatThrownBy(() -> cells.getCell(List.of(0))).hasMessageContaining("Cell coordinates should have dimension 2");
            assertThatThrownBy(() -> cells.getCell(List.of(0, 0, 0))).isInstanceOf(RuntimeException.class);
        }
    }

    /** With only CELL_ORDINAL asked for, no cell is worked out: the cell source is never asked. */
    @Test
    void onlyTheOrdinalAskedForReadsNoCell() {
        AtomicInteger fetches = new AtomicInteger();
        try (World world = shop().cellsThrough(source -> (query, context, sink) -> {
            fetches.incrementAndGet();
            source.fetch(query, context, sink);
        })) {
            run(world, "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[FR]} ON 1 FROM [Sales] CELL PROPERTIES CELL_ORDINAL");
            assertThat(fetches.get()).isZero();
        }
    }

    private static List<List<String>> columns(CellSet result) {
        return result.getAxes().get(0).getPositions().stream()
                .map(p -> p.getMembers().stream().map(m -> m.getUniqueName()).toList()).toList();
    }

    private static List<Object> values(CellSet result) {
        int n = result.getAxes().get(0).getPositions().size();
        return IntStream.range(0, n).mapToObj(i -> result.getCell(List.of(i)).getValue()).toList();
    }

    /** A query as a client sends it answers the same axes and cells as the same query without the client's additions. */
    @Test
    void aTypicalClientQueryAnswersWhatThePlainQueryAnswers() {
        try (World world = shop()) {
            CellSet client = run(world, "SELECT NON EMPTY CrossJoin("
                    + "Hierarchize(AddCalculatedMembers({DrilldownLevel({[Geo].[Geo].[All Geo]})})),"
                    + " Hierarchize(AddCalculatedMembers({DrilldownLevel({[Year].[Year].[All Year]})})))"
                    + " DIMENSION PROPERTIES PARENT_UNIQUE_NAME, HIERARCHY_UNIQUE_NAME ON COLUMNS"
                    + " FROM [Sales] WHERE ([Measures].[Amount])"
                    + " CELL PROPERTIES VALUE, FORMAT_STRING, LANGUAGE, BACK_COLOR, FORE_COLOR, FONT_FLAGS");
            CellSet plain = run(world, "SELECT NON EMPTY CrossJoin("
                    + "{[Geo].[Geo].[All Geo], [Geo].[Geo].[DE], [Geo].[Geo].[FR]},"
                    + " {[Year].[Year].[All Year], [Year].[Year].[2023], [Year].[Year].[2024]}) ON COLUMNS"
                    + " FROM [Sales] WHERE ([Measures].[Amount])");

            assertThat(columns(client)).isNotEmpty().isEqualTo(columns(plain));
            assertThat(values(client)).isEqualTo(values(plain));
        }
    }
}
