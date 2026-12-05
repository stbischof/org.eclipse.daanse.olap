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
package org.eclipse.daanse.olap.testkit.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.eclipse.daanse.olap.testkit.world.NativeSeam.Ask;
import org.eclipse.daanse.olap.testkit.result.AxisView;
import org.eclipse.daanse.olap.testkit.result.CellView;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultView;
import org.opentest4j.AssertionFailedError;

/**
 * Checks that a set which came through the native seam is the set the engine computes itself, as in
 * {@code assertThatNative(throughTheSeam).agreesWith(world.run(mdx))}.
 *
 * <p>Both runs are compared axis by axis over their member unique names and then cell by cell over what the
 * cells show; the first line that differs is shown with both sides.
 */
public final class NativeAssert {

    private final QueryOutcome run;

    private NativeAssert(QueryOutcome run) {
        this.run = Objects.requireNonNull(run, "run");
    }

    /** The run whose set came through the seam. */
    public static NativeAssert assertThatNative(QueryOutcome throughTheSeam) {
        return new NativeAssert(throughTheSeam);
    }

    /** Fails unless the other run, computed without the seam, has the same axes and the same cells. */
    public NativeAssert agreesWith(QueryOutcome withoutTheSeam) {
        ResultView left = viewOf(run, "the run through the seam");
        ResultView right = viewOf(withoutTheSeam, "the run without the seam");
        List<String> differences = new ArrayList<>();
        if (left.axisCount() != right.axisCount()) {
            differences.add("axis count: through the seam " + left.axisCount() + ", without it " + right.axisCount());
        }
        for (int ordinal = 0; ordinal < Math.min(left.axisCount(), right.axisCount()); ordinal++) {
            AxisView here = left.axes().get(ordinal);
            AxisView there = right.axes().get(ordinal);
            if (!here.uniqueNames().equals(there.uniqueNames())) {
                differences.add(here.name() + ": through the seam " + here.uniqueNames() + ", without it "
                        + there.uniqueNames());
            }
        }
        if (differences.isEmpty()) {
            differences.addAll(cellDifferences(left, right));
        }
        if (!differences.isEmpty()) {
            throw new AssertionFailedError("the set through the seam is not the set the engine computes\n"
                    + String.join("\n", differences));
        }
        return this;
    }

    /** Fails unless the axis of this run holds exactly the tuples the native evaluator answers. */
    public NativeAssert deliversTheTuplesOf(FakeNativeEvaluator evaluator, int axisOrdinal) {
        ResultView view = viewOf(run, "the run through the seam");
        AxisView axis = view.axis(axisOrdinal).orElseThrow(() -> new AssertionFailedError("expected an axis "
                + axisOrdinal + ", the result has " + view.axes().stream().map(AxisView::name).toList()));
        List<String> onTheAxis = axis.positions().stream().map(position -> position.members().stream()
                .map(member -> member.uniqueName()).toList().toString()).toList();
        if (!onTheAxis.equals(evaluator.tupleNames())) {
            throw new AssertionFailedError("expected " + axis.name() + " to hold the tuples of the native answer\n"
                    + "native answer: " + evaluator.tupleNames() + "\non the axis:   " + onTheAxis);
        }
        return this;
    }

    /** Fails unless the seam was asked for this function and answered it. */
    public NativeAssert wentThrough(NativeAsks seam, String function) {
        boolean answered = seam.asks().stream()
                .anyMatch(ask -> ask.function().equalsIgnoreCase(function) && ask.answered());
        if (!answered) {
            throw new AssertionFailedError("expected the seam to answer " + function + "\nthe seam was asked:\n"
                    + seam.describe());
        }
        return this;
    }

    /** Fails unless the seam was asked for this function and answered nothing, so the engine computed it. */
    public NativeAssert wasAskedAndDeclined(NativeAsks seam, String function) {
        boolean declined = seam.asks().stream()
                .anyMatch(ask -> ask.function().equalsIgnoreCase(function) && !ask.answered());
        if (!declined) {
            throw new AssertionFailedError("expected the seam to be asked for " + function
                    + " and to answer nothing\nthe seam was asked:\n" + seam.describe());
        }
        return this;
    }

    /** Fails unless the seam was never asked, as for a query whose set no function hands over. */
    public NativeAssert neverAsked(NativeAsks seam) {
        List<Ask> asks = seam.asks();
        if (!asks.isEmpty()) {
            throw new AssertionFailedError("expected the seam to stay unasked\nthe seam was asked:\n"
                    + seam.describe());
        }
        return this;
    }

    private static List<String> cellDifferences(ResultView left, ResultView right) {
        List<String> differences = new ArrayList<>();
        if (left.cells().size() != right.cells().size()) {
            differences.add("cell count: through the seam " + left.cells().size() + ", without it "
                    + right.cells().size());
            return differences;
        }
        for (int i = 0; i < left.cells().size(); i++) {
            CellView here = left.cells().get(i);
            CellView there = right.cells().get(i);
            if (!here.shortText().equals(there.shortText())) {
                differences.add("cell " + here.coord() + ": through the seam " + here.shortText() + ", without it "
                        + there.shortText());
            }
        }
        return differences;
    }

    private static ResultView viewOf(QueryOutcome outcome, String which) {
        return outcome.view().orElseThrow(() -> new AssertionFailedError(which + " did not succeed: "
                + outcome.describeFailure()));
    }
}
