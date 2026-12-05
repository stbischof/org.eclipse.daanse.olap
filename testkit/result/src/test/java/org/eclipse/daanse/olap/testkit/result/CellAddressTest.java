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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.axis;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.tuple;
import static org.eclipse.daanse.olap.testkit.result.FakeResult.tuples;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.axes;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.ordinal;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.rowColumn;

import org.eclipse.daanse.olap.testkit.core.Fake;
import org.eclipse.daanse.olap.testkit.core.FakeHierarchy;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class CellAddressTest {

    private static FakeResult storesAcrossMeasuresDown() {
        return FakeResult.of(axis(Shop.BERLIN, Shop.JENA), axis(Shop.AMOUNT, Shop.MARGIN)).cells(FakeCell.value(10),
                FakeCell.value(20), FakeCell.value(1), FakeCell.value(2));
    }

    private static FakeResult twoTimeHierarchies() {
        return FakeResult.of(axis(Shop.AMOUNT), tuples(tuple(Shop.Y2024, Shop.W01), tuple(Shop.Y2025, Shop.W02)))
                .cells(FakeCell.value(1), FakeCell.value(2));
    }

    @Test
    void membersNameACellWhateverAxisTheyStandOn() {
        assertThatMdx(Shop.twoByTwo()).cell(on("Store", "Berlin"), on("Measures", "Margin")).hasValue(0.25);
        assertThatMdx(storesAcrossMeasuresDown()).cell(on("Store", "Jena"), on("Measures", "Amount")).hasValue(20);
        assertThatMdx(Shop.threeAxes()).cell(on("Store", "Jena"), on("Time", "2025"), on("Measures", "Amount"))
                .isEmpty();
        assertThatMdx(Shop.twoByTwo()).cell(on("[Store].[Store]", "[Store].[Store].[Jena]"), on("Measures", "Amount"))
                .isEmpty();
    }

    @Test
    void uniqueNamesNameACell() {
        assertThatMdx(Shop.twoByTwo()).cell("[Store].[Store].[Berlin]", "[Measures].[Amount]").hasValue(10);
        assertThatMdx(Shop.threeAxes()).cell("[Store].[Store].[Jena]", "[Time].[Time].[2024]", "[Measures].[Amount]")
                .hasValue(20);
    }

    @Test
    void aHierarchyIsFoundByUniqueNameBeforeNameBeforeDimension() {
        assertThatMdx(twoTimeHierarchies()).cell(on("Time", "2025")).hasValue(2);
        assertThatMdx(twoTimeHierarchies()).cell(on("[Time].[Weekly]", "W01")).hasValue(1);
        assertThatMdx(twoTimeHierarchies()).cell(on("Weekly", "W02")).hasValue(2);
    }

    @Test
    void anUnknownOrMissingMemberIsNamedWithWhatThereIs() {
        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).cell(on("Store", "Paris"), on("Measures", "Amount")))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("no cell: no member Store=Paris of [Store].[Store] on ROWS; there are [Berlin, Jena]");
        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).cell(on("Product", "Tea")))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("no hierarchy \"Product\" in the result; there are [[Measures], [Store].[Store]]");
    }

    @Test
    void aCellNotFixedOnEveryAxisIsAmbiguous() {
        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).cell(on("Store", "Berlin")))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("ambiguous: 2 cells match: [Store=Berlin, Measures=Amount] (axes 0,0), "
                        + "[Store=Berlin, Measures=Margin] (axes 1,0)");
    }

    @Test
    void aDimensionOfTwoHierarchiesOnTheAxesIsAmbiguous() {
        FakeResult result = FakeResult.of(axis(Shop.AMOUNT), tuples(tuple(Shop.BERLIN, Shop.W01)))
                .cells(FakeCell.value(1));
        FakeResult both = FakeResult.of(axis(Shop.AMOUNT), tuples(tuple(Shop.Y2024, Shop.W01)))
                .cells(FakeCell.value(1));

        assertThatMdx(result).cell(on("Time", "W01")).hasValue(1);
        assertThatMdx(both).cell(on("Time", "2024")).hasValue(1);
        assertThatThrownBy(() -> assertThatMdx(ambiguousDimension()).cell(on("Calendar", "2024")))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("ambiguous: \"Calendar\" names the hierarchies [[Calendar].[Year], "
                        + "[Calendar].[Week]]; name one by its unique name");
    }

    private static FakeResult ambiguousDimension() {
        FakeHierarchy year = Fake.hierarchy("Calendar", "Year").level("Year")
                .members("2024").build();
        FakeHierarchy week = Fake.hierarchy("Calendar", "Week").level("Week")
                .members("W01").build();
        return FakeResult.of(axis(Shop.AMOUNT), tuples(tuple(year.member("2024"), week.member("W01"))))
                .cells(FakeCell.value(1));
    }

    @Test
    void aMemberOnlyInTheSlicerFixesNothing() {
        FakeResult result = Shop.twoByTwo().slicer(Shop.Y2024);

        assertThatMdx(result).cell(on("Store", "Berlin"), on("Measures", "Amount"), on("Time", "2024")).hasValue(10);
        assertThatThrownBy(() -> assertThatMdx(result).cell(on("Store", "Berlin"), on("Measures", "Amount"),
                on("Time", "2025"))).isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("Time=2025 is neither on an axis nor in the slicer [[Time].[Time].[2024]]");
    }

    @Test
    void rowAndColumnNamesNameACellOfTwoAxes() {
        assertThatMdx(Shop.twoByTwo()).cell("Jena", "Margin").isError();

        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).cell("Paris", "Amount"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("no position \"Paris\" on ROWS; there are [Berlin, Jena]");
        assertThatThrownBy(() -> assertThatMdx(Shop.threeAxes()).cell("Berlin", "Amount"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("a cell by row and column name needs 2 axes, the result has 3");
    }

    @Test
    void positionsAndOrdinalsNameACell() {
        assertThatMdx(Shop.twoByTwo()).cellAt(rowColumn(0, 1)).hasValue(0.25);
        assertThatMdx(Shop.threeAxes()).cellAt(axes(0, 0, 1)).hasValue(30);
        assertThatMdx(Shop.threeAxes()).cellAt(ordinal(1)).hasValue(20);

        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).cellAt(axes(0, 2)))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("no cell at (axes 0,2), the axes [COLUMNS, ROWS] have [2, 2] positions");
        assertThatThrownBy(() -> assertThatMdx(Shop.threeAxes()).cellAt(rowColumn(0, 0)))
                .isInstanceOf(AssertionFailedError.class).hasMessageContaining("rowColumn(..) needs 2 axes");
        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).cellAt(ordinal(4)))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("no cell of ordinal 4, the result has 4 cells");
    }
}
