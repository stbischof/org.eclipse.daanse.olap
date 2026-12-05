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
import org.eclipse.daanse.olap.testkit.result.ComparisonReport.Verdict;
import org.opentest4j.AssertionFailedError;

/**
 * Where the outcome of each check goes: fail fast with one error per failed check, or collect everything and
 * fail once at the end, for example {@code Checks.failFast(view).other("rows: expected 2", 2, 3)}.
 */
abstract class Checks {

    final ResultView view;

    private Checks(ResultView view) {
        this.view = view;
    }

    static Checks failFast(ResultView view) {
        return new FailFast(view);
    }

    static Soft soft(ResultView view) {
        return new Soft(view);
    }

    abstract void cell(CellOutcome outcome);

    abstract void other(String message, Object expected, Object actual);

    abstract void report(ComparisonReport report, Object expected, Object actual);

    void report(ComparisonReport report) {
        report(report, null, null);
    }

    private static final class FailFast extends Checks {

        FailFast(ResultView view) {
            super(view);
        }

        @Override
        void cell(CellOutcome outcome) {
            if (outcome.verdict() != Verdict.FAILED) {
                return;
            }
            String matrix = new ComparisonReport(view, List.of(outcome), List.of()).matrix();
            throw new AssertionFailedError("cell " + outcome.where() + ": expected " + outcome.expected()
                    + ", but was " + outcome.actual() + "\n" + matrix, outcome.expected(), outcome.actual());
        }

        @Override
        void other(String message, Object expected, Object actual) {
            String context = view == null ? "" : "\n" + view;
            if (expected == null && actual == null) {
                throw new AssertionFailedError(message + context);
            }
            throw new AssertionFailedError(message + context, expected, actual);
        }

        @Override
        void report(ComparisonReport report, Object expected, Object actual) {
            if (report.isSuccessful()) {
                return;
            }
            if (expected == null && actual == null) {
                throw new AssertionFailedError(report.toString());
            }
            throw new AssertionFailedError(report.toString(), expected, actual);
        }
    }

    /**
     * Collects every outcome and fails once, for example {@code Checks.soft(view).finish()}.
     */
    static final class Soft extends Checks {

        private final List<CellOutcome> cells = new ArrayList<>();
        private final List<String> otherFailures = new ArrayList<>();

        Soft(ResultView view) {
            super(view);
        }

        @Override
        void cell(CellOutcome outcome) {
            cells.add(outcome);
        }

        @Override
        void other(String message, Object expected, Object actual) {
            if (!otherFailures.contains(message)) {
                otherFailures.add(message);
            }
        }

        @Override
        void report(ComparisonReport report, Object expected, Object actual) {
            cells.addAll(report.cells());
            report.otherFailures().forEach(failure -> other(failure, null, null));
        }

        void finish() {
            ComparisonReport report = new ComparisonReport(view, cells, otherFailures);
            if (!report.isSuccessful()) {
                throw new AssertionFailedError(report.toString());
            }
        }
    }
}
