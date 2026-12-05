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
import static org.eclipse.daanse.olap.testkit.result.Expect.closeTo;
import static org.eclipse.daanse.olap.testkit.result.Expect.empty;
import static org.eclipse.daanse.olap.testkit.result.Expect.error;
import static org.eclipse.daanse.olap.testkit.result.Expect.grid;
import static org.eclipse.daanse.olap.testkit.result.Expect.row;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class CellsAssertTest {

    @Test
    void valuesAreTheExactListInReadingOrder() {
        assertThatMdx(Shop.threeAxes()).values(10, 20, 30.0, null);

        assertThatThrownBy(() -> assertThatMdx(Shop.threeAxes()).values(10, 20, 31, null))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("MDX result: 1 of 4 checked cells failed")
                .hasMessageContaining("[Store=Berlin, Measures=Amount, Time=2025] (axes 0,0,1)  expected 31, actual 30");
        assertThatThrownBy(() -> assertThatMdx(Shop.threeAxes()).values(10, 20, 30))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("all cells: expected 3 cells [10, 20, 30] but has 4 [10, 20, 30, null]");
    }

    @Test
    void rowsCompareAGridOfTwoAxes() {
        assertThatMdx(Shop.twoByTwo()).rows(row(10, closeTo(0.25, 1e-9)), row(empty(), error()));

        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).rows(row(10, 0.3), row(empty(), error())))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("✗ exp=0.3 act=0.25")
                .hasMessageContaining("✓ 10.00");
    }

    @Test
    void aRowAColumnAPageAndASliceAreGroupsOfCells() {
        assertThatMdx(Shop.twoByTwo()).row("Berlin").hasValues(10, 0.25);
        assertThatMdx(Shop.twoByTwo()).column("Amount").hasValues(10, null);
        assertThatMdx(Shop.threeAxes()).pageOf("2025").hasValues(30, null).rows(row(30), row(empty()));
        assertThatMdx(Shop.threeAxes()).slice(on("Time", "2024")).hasValues(10, 20).rows(row(10), row(20));
        assertThatMdx(Shop.threeAxes()).slice(on("Store", "Berlin")).hasValues(10, 30);

        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).row("Jena").hasValues(null, 1))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("[Store=Jena, Measures=Margin] (axes 1,1)  expected 1, actual ERROR");
        assertThatThrownBy(() -> assertThatMdx(Shop.threeAxes()).row("Berlin"))
                .isInstanceOf(AssertionFailedError.class).hasMessageContaining("row(..) needs 2 axes");
        assertThatThrownBy(() -> assertThatMdx(Shop.threeAxes()).slice(on("Store", "Berlin")).rows(row(10)))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("rows(..) needs the cells of one whole page");
    }

    @Test
    void everyNoAndAnyCellAreChecked() {
        assertThatMdx(Shop.threeAxes()).allCells().areNotErrors();
        assertThatMdx(Shop.threeAxes()).noCell().isError();
        assertThatMdx(Shop.threeAxes()).anyCell().isEmpty();
        assertThatMdx(Shop.twoByTwo()).containsValue(0.25);

        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).allCells().areNotErrors())
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("[Store=Jena, Measures=Margin] (axes 1,1)  expected not ERROR");
        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).noCell().isEmpty())
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("[Store=Jena, Measures=Amount] (axes 0,1)  expected not EMPTY");
        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).containsValue(42))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("any cell: expected any cell to be 42, none of 4 is: [10.00, 0.25, (empty), #ERR]");
        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).allCells().isNotEmpty())
                .isInstanceOf(AssertionFailedError.class).hasMessageContaining("2 of 4 checked cells failed");
    }

    @Test
    void matchesThrowsOnceWithTheWholeReport() {
        assertThatMdx(Shop.twoByTwo()).matches(grid(row(10, 0.25), row(empty(), error())));

        assertThatThrownBy(() -> assertThatMdx(Shop.twoByTwo()).matches(grid(row(11, 0.3), row(empty(), error()))))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContaining("MDX result: 2 of 4 checked cells failed (2 passed, 2 failed, 0 skipped)")
                .hasMessageContaining("✗ exp=11 act=10.00").hasMessageContaining("✗ exp=0.3 act=0.25")
                .hasMessageContaining("[Store=Berlin, Measures=Amount] (axes 0,0)  expected 11, actual 10 (Integer");
    }
}
