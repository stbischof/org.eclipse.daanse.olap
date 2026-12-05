/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.axis;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.tuple;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.tuples;

import java.util.List;

import org.junit.jupiter.api.Test;

class ResultViewTest {

    @Test
    void theAxesAreNamedByTheirOrdinalsUpToAxisN() {
        FakeResult result = FakeResult.of(axis(Shop.AMOUNT), axis(Shop.BERLIN), axis(Shop.Y2024), axis(Shop.W01),
                axis(Shop.MARGIN), axis(Shop.JENA)).cells(FakeCell.value(1));

        ResultView view = ResultView.of(result);

        assertThat(view.axes()).extracting(AxisView::name).containsExactly("COLUMNS", "ROWS", "PAGES", "CHAPTERS",
                "SECTIONS", "AXIS(5)");
        assertThat(view.axes()).extracting(AxisView::ordinal).containsExactly(0, 1, 2, 3, 4, 5);
        assertThat(view.slicer().name()).isEqualTo("SLICER");
        assertThat(view.slicer().ordinal()).isEqualTo(-1);
    }

    @Test
    void aPositionIsATupleOfMembersWithTheirHierarchyLevelAndDepth() {
        FakeResult result = FakeResult.of(axis(Shop.AMOUNT),
                tuples(tuple(Shop.BERLIN, Shop.Y2024), tuple(Shop.JENA, Shop.Y2025)))
                .cells(FakeCell.value(1), FakeCell.value(2));

        AxisView rows = ResultView.of(result).axes().get(1);

        assertThat(rows.names()).containsExactly("Berlin / 2024", "Jena / 2025");
        assertThat(rows.hierarchies()).containsExactly("[Store].[Store]", "[Time].[Time]");
        MemberView year = rows.position(0).member("Time").orElseThrow();
        assertThat(year.name()).isEqualTo("2024");
        assertThat(year.uniqueName()).isEqualTo("[Time].[Time].[2024]");
        assertThat(year.levelName()).isEqualTo("Year");
        assertThat(year.dimensionName()).isEqualTo("Time");
        assertThat(year.caption()).isEqualTo("2024");
    }

    @Test
    void aCellKeepsStateValueFormatAndProperties() {
        ResultView view = ResultView.of(Shop.twoByTwo());

        CellView berlin = view.cell(Coord.of(0, 0)).orElseThrow();
        assertThat(berlin.state()).isEqualTo(CellState.VALUE);
        assertThat(berlin.value()).isEqualTo(10);
        assertThat(berlin.formattedValue()).isEqualTo("10.00");
        assertThat(berlin.formatString()).isEqualTo("#,##0.00");
        assertThat(berlin.property("FORE_COLOR")).isEqualTo("255");
        assertThat(view.cell(Coord.of(0, 1)).orElseThrow().state()).isEqualTo(CellState.EMPTY);
        CellView error = view.cell(Coord.of(1, 1)).orElseThrow();
        assertThat(error.state()).isEqualTo(CellState.ERROR);
        assertThat(error.errorText()).isEqualTo("Division by zero");
        assertThat(error.errorType()).isEqualTo("IllegalStateException");
        assertThat(view.cells()).extracting(CellView::ordinal).containsExactly(0, 1, 2, 3);
    }

    @Test
    void theCellSetGivesTheSameViewAsTheResult() {
        FakeResult result = Shop.twoByTwo().slicer(Shop.Y2024);

        ResultView fromResult = ResultView.of(result);
        ResultView fromCellSet = ResultView.of(result.asCellSet());

        assertThat(fromCellSet.axisNames()).isEqualTo(fromResult.axisNames());
        assertThat(fromCellSet.cells()).isEqualTo(fromResult.cells());
        assertThat(fromCellSet.slicer().uniqueNames()).isEqualTo(List.of("[Time].[Time].[2024]"));
        assertThat(fromCellSet.toString()).isEqualTo(fromResult.toString());
    }

    @Test
    void aCellIsDescribedByItsMembersRowFirstAndItsCoordinates() {
        ResultView view = ResultView.of(Shop.twoByTwo());

        assertThat(view.describe(Coord.of(1, 0))).isEqualTo("[Store=Berlin, Measures=Margin] (axes 1,0)");
    }

    @Test
    void theViewPrintsAsAMatrixOfFormattedValues() {
        assertThat(ResultView.of(Shop.twoByTwo()).toString()).isEqualTo("""
                           Amount    Margin
                  Berlin   10.00     0.25
                  Jena     (empty)   #ERR
                """);
    }
}
