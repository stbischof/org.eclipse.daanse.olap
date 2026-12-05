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
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.time.Duration;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class SoftlyTest {

    private static QueryOutcome run() {
        return QueryOutcome.succeeded("SELECT", ResultView.of(Shop.threeAxes().slicer(Shop.W02)), Duration.ofMillis(5),
                OptionalInt.empty(), OptionalInt.empty());
    }

    @Test
    void allChecksPassWithoutError() {
        assertThatMdx(run()).softly(s -> {
            s.completedWithin(Duration.ofSeconds(1));
            s.hasAxisCount(3);
            s.rows().hasNames("Berlin", "Jena");
            s.pages().hasNames("2024", "2025");
            s.slicer().hasMembers("[Time].[Weekly].[W02]");
            s.cell(on("Store", "Berlin"), on("Measures", "Amount"), on("Time", "2024")).hasValue(10);
        });
    }

    @Test
    void threeFailedChecksGiveOneErrorWithAllThreeAndTheMatrix() {
        AssertionFailedError error = catchThrowableOfType(AssertionFailedError.class,
                () -> assertThatMdx(run()).softly(s -> {
                    s.completedWithin(Duration.ofSeconds(1));
                    s.rows().hasNames("Berlin", "Jena", "Paris");
                    s.cell(on("Store", "Berlin"), on("Measures", "Amount"), on("Time", "2024")).hasValue(10)
                            .isFormattedAs("10");
                    s.cell(on("Store", "Jena"), on("Measures", "Amount"), on("Time", "2025")).hasValue(40);
                    s.cell(on("Store", "Berlin"), on("Measures", "Amount"), on("Time", "2025")).hasValue(99)
                            .isNotEmpty();
                }));

        assertThat(error.getMessage())
                .startsWith("MDX result: 2 of 3 checked cells failed, 1 other check failed")
                .contains("PAGES = 2024", "PAGES = 2025")
                .contains("✓ 10", "✗ exp=40 act=(empty)", "✗ exp=99 act=30")
                .contains("[Store=Jena, Measures=Amount, Time=2025] (axes 0,1,1)  expected 40, actual EMPTY")
                .contains("[Store=Berlin, Measures=Amount, Time=2025] (axes 0,0,1)  expected 99, actual 30")
                .contains("ROWS: expected names [Berlin, Jena, Paris] but was [Berlin, Jena]");
    }

    @Test
    void aFailedQueryIsReportedOnceAndTheRestIsSkipped() {
        QueryOutcome failed = QueryOutcome.failed("SELECT", new IllegalStateException("boom"), Duration.ZERO);

        AssertionFailedError error = catchThrowableOfType(AssertionFailedError.class,
                () -> assertThatMdx(failed).softly(s -> {
                    s.rows().hasNames("Berlin");
                    s.cell("Berlin", "Amount").hasValue(10);
                }));

        assertThat(error.getMessage()).startsWith("MDX result: 0 of 0 checked cells failed, 1 other check failed")
                .contains("IllegalStateException: boom");
    }
}
