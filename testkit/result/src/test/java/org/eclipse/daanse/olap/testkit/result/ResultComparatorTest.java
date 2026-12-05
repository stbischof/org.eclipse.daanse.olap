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
import static org.eclipse.daanse.olap.testkit.result.Expect.any;
import static org.eclipse.daanse.olap.testkit.result.Expect.empty;
import static org.eclipse.daanse.olap.testkit.result.Expect.error;
import static org.eclipse.daanse.olap.testkit.result.Expect.errorContaining;
import static org.eclipse.daanse.olap.testkit.result.Expect.expect;
import static org.eclipse.daanse.olap.testkit.result.Expect.grid;
import static org.eclipse.daanse.olap.testkit.result.Expect.row;
import static org.eclipse.daanse.olap.testkit.result.Expect.value;
import static org.eclipse.daanse.olap.testkit.result.CellAddress.members;
import static org.eclipse.daanse.olap.testkit.result.MemberRef.on;

import org.eclipse.daanse.olap.testkit.result.ComparisonReport.Verdict;
import org.junit.jupiter.api.Test;

class ResultComparatorTest {

    private final ResultView twoByTwo = ResultView.of(Shop.twoByTwo());

    @Test
    void aMatchingGridPassesEveryCellAndSkipsAny() {
        ComparisonReport report = ResultComparator.compare(twoByTwo,
                grid(row(value(10).formatted("10.00"), 0.25), row(empty(), any())));

        assertThat(report.isSuccessful()).isTrue();
        assertThat(report.passed()).isEqualTo(3);
        assertThat(report.skipped()).isEqualTo(1);
        assertThat(report.failed()).isZero();
    }

    @Test
    void theReportMarksEveryCellInAMatrixWithoutThrowing() {
        ComparisonReport report = ResultComparator.compare(twoByTwo,
                grid(row(10, value(0.3)), row(value(20), errorContaining("Division"))));

        assertThat(report.isSuccessful()).isFalse();
        assertThat(report.failed()).isEqualTo(2);
        assertThat(report.cells()).extracting(ComparisonReport.CellOutcome::verdict).containsExactly(Verdict.PASSED,
                Verdict.FAILED, Verdict.FAILED, Verdict.PASSED);
        assertThat(report.summary()).isEqualTo("MDX result: 2 of 4 checked cells failed");
        assertThat(report.matrix()).isEqualTo("""
                           Amount                 Margin
                  Berlin   ✓ 10.00                ✗ exp=0.3 act=0.25
                  Jena     ✗ exp=20 act=(empty)   ✓ #ERR
                """);
        assertThat(report.details()).contains(
                "[Store=Jena, Measures=Amount] (axes 0,1)  expected 20, actual EMPTY (formatted \"\")");
    }

    @Test
    void aGridOfTheWrongSizeIsReportedAndTheOverlapCompared() {
        ComparisonReport report = ResultComparator.compare(twoByTwo, grid(row(10, 0.25)));

        assertThat(report.otherFailures()).containsExactly("grid: expected 1 rows x 2 columns, the result has "
                + "2 rows x 2 columns (rows [Berlin, Jena], columns [Amount, Margin])");
        assertThat(report.passed()).isEqualTo(2);
    }

    @Test
    void singleCellsAreComparedByAddressAndTheRestIsNotChecked() {
        ComparisonReport report = ResultComparator.compare(twoByTwo, expect().at("Berlin", "Amount", value(10))
                .at(members(on("Store", "Jena"), on("Measures", "Margin")), error()).at("Paris", "Amount", empty()));

        assertThat(report.passed()).isEqualTo(2);
        assertThat(report.otherFailures()).containsExactly(
                "expected EMPTY at a cell: no position \"Paris\" on ROWS; there are [Berlin, Jena]");
        assertThat(report.matrix()).contains("· 0.25").contains("✓ 10.00");
    }

    @Test
    void aResultOfThreeAxesGivesOneMatrixPerPage() {
        ComparisonReport report = ResultComparator.compare(ResultView.of(Shop.threeAxes()),
                expect().at(members(on("Store", "Berlin"), on("Time", "2024")), value(10))
                        .at(members(on("Store", "Jena"), on("Time", "2025")), value(1)));

        assertThat(report.matrix()).contains("PAGES = 2024").contains("PAGES = 2025").contains("✗ exp=1 act=(empty)");
        assertThat(ResultComparator.compare(ResultView.of(Shop.threeAxes()), grid(row(10))).otherFailures())
                .containsExactly("a grid covers 2 axes, the result has 3 [COLUMNS, ROWS, PAGES]; compare one page at a time");
    }
}
