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

import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;
import java.util.OptionalInt;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.result.Axis;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.Result;

/**
 * Runs one MDX query on a fresh statement (the only way the query timeout applies), measures it and keeps either
 * the result or the failure, for example {@code QueryOutcome run = MdxRun.on(connection).mdx(mdx).execute();}.
 */
public final class MdxRun {

    private final Connection connection;
    private final String mdx;

    private MdxRun(Connection connection, String mdx) {
        this.connection = Objects.requireNonNull(connection, "connection");
        this.mdx = mdx;
    }

    public static MdxRun on(Connection connection) {
        return new MdxRun(connection, null);
    }

    public MdxRun mdx(String query) {
        return new MdxRun(connection, Objects.requireNonNull(query, "mdx"));
    }

    /**
     * @return the result or the failure of the query, with the time it took
     */
    public QueryOutcome execute() {
        if (mdx == null) {
            throw new IllegalStateException("no MDX to run; call mdx(..) first");
        }
        long start = System.nanoTime();
        Statement statement = null;
        CellSet cellSet = null;
        try {
            statement = connection.createStatement();
            cellSet = statement.executeQuery(mdx);
            ResultView view = ResultView.of(cellSet);
            Duration took = Duration.ofNanos(System.nanoTime() - start);
            Execution execution = cellSet instanceof Execution e ? e : null;
            return QueryOutcome.succeeded(mdx, view, took, counter(execution, true), counter(execution, false));
        } catch (RuntimeException failure) {
            return QueryOutcome.failed(mdx, failure, Duration.ofNanos(System.nanoTime() - start));
        } finally {
            closeQuietly(cellSet, statement);
        }
    }

    /**
     * Runs the query and hands out the result of the engine itself, still open, for what a result does rather
     * than what it shows; {@link #execute()} is the way to check what it shows.
     */
    public Result result() {
        if (mdx == null) {
            throw new IllegalStateException("no MDX to run; call mdx(..) first");
        }
        return connection.execute(connection.parseQuery(mdx));
    }

    /**
     * Runs the query and hands out its single cell, for a cell that does something: drill-through, write-back.
     */
    public Cell onlyCell() {
        Result result = result();
        for (Axis axis : result.getAxes()) {
            if (axis.getPositions().size() != 1) {
                throw new IllegalStateException("onlyCell() needs a result of one cell, " + mdx + " has axes of "
                        + Arrays.stream(result.getAxes()).map(a -> a.getPositions().size()).toList() + " positions");
            }
        }
        return result.getCell(new int[result.getAxes().length]);
    }

    private static OptionalInt counter(Execution execution, boolean hits) {
        if (execution == null) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of(hits ? execution.getExpCacheHitCount() : execution.getExpCacheMissCount());
        } catch (RuntimeException unanswered) {
            return OptionalInt.empty();
        }
    }

    private static void closeQuietly(CellSet cellSet, Statement statement) {
        try {
            if (cellSet != null) {
                cellSet.close();
            }
        } catch (RuntimeException closingFailed) {
        }
        try {
            if (statement != null) {
                statement.close();
            }
        } catch (RuntimeException closingFailed) {
        }
    }
}
