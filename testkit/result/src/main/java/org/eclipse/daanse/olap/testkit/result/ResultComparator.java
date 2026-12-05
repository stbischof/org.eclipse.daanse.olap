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

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.testkit.result.ComparisonReport.CellOutcome;

/**
 * Compares a result with expectations cell by cell and reports every cell, never throwing, for example
 * {@code ResultComparator.compare(view, grid(row(value(10), empty()))).isSuccessful()}.
 */
public final class ResultComparator {

    private ResultComparator() {
    }

    /**
     * @return how every expected cell turned out, and the problems with the grid or with addresses
     */
    public static ComparisonReport compare(ResultView view, Expectations expectations) {
        List<CellOutcome> outcomes = new ArrayList<>();
        List<String> otherFailures = new ArrayList<>();
        expectations.evaluate(view, outcomes, otherFailures);
        return new ComparisonReport(view, outcomes, otherFailures);
    }
}
