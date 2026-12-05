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

import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.runtime.QueryTable;
import org.eclipse.daanse.olap.testkit.result.AxisView;
import org.eclipse.daanse.olap.testkit.result.Expect;
import org.eclipse.daanse.olap.testkit.result.FailureAssert;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultAssert;
import org.eclipse.daanse.olap.testkit.result.ResultAssertions;

/**
 * Short assertions on the result of an MDX query; the query runs once, at the first assertion, and
 * {@link #result()} opens every check of {@code testkit.result} on the same run.
 *
 * <pre>{@code
 * MdxAssert.that(world, "SELECT {[Measures].[Amount]} ON 0, [Store].[City].Members ON 1 FROM [Sales]")
 *     .hasRows("Berlin", "Jena")
 *     .returnsCells(10, 20)
 *     .result().cell("Jena", "Amount").isFormattedAs("20");
 * }</pre>
 */
public final class MdxAssert {

    private final World world;
    private final Connection connection;
    private final String mdx;
    private QueryOutcome outcome;

    private MdxAssert(World world, Connection connection, String mdx) {
        this.world = world;
        this.connection = connection;
        this.mdx = mdx;
    }

    public static MdxAssert that(Connection connection, String mdx) {
        return new MdxAssert(null, connection, mdx);
    }

    /** The query over a connection with the default role of the world. */
    public static MdxAssert that(World world, String mdx) {
        return new MdxAssert(world, null, mdx);
    }

    /** Every check of {@code testkit.result} on one run of the query over the world. */
    public static ResultAssert assertThatMdx(World world, String mdx) {
        return that(world, mdx).result();
    }

    /** The run of the query: its result or its failure, and the time it took. */
    public QueryOutcome outcome() {
        if (outcome == null) {
            outcome = world != null ? world.run(mdx) : MdxRun.on(connection).mdx(mdx).execute();
        }
        return outcome;
    }

    /** The checks on run time, failure, axes and cells of the run. */
    public ResultAssert result() {
        return ResultAssertions.assertThatMdx(outcome());
    }

    /** What running the query once more fetches, in a world that is {@link World#tracing() traced}. */
    public LoadAssert loading() {
        if (world == null) {
            throw new IllegalStateException("loading() needs a traced world: MdxAssert.that(world, mdx)");
        }
        return LoadAssert.assertThatLoading(world, mdx);
    }

    private ResultAssert succeeded() {
        return result().succeeded();
    }

    /** The positions of an axis, each written as the unique names of its members joined by a comma. */
    public MdxAssert returnsAxis(int axis, String... positions) {
        succeeded().axis(axis);
        AxisView read = outcome().view().orElseThrow().axis(axis).orElseThrow();
        List<String> actual = Texts.uniqueNames(read);
        if (!actual.equals(List.of(positions))) {
            throw Texts.mismatch(read.name() + " of " + mdx + "\n" + outcome().view().orElseThrow(),
                    List.of(positions), actual);
        }
        return this;
    }

    /** The members of the columns, by name; a tuple is written with its names joined by {@code " / "}. */
    public MdxAssert hasColumns(String... names) {
        succeeded().columns().hasNames(names);
        return this;
    }

    /** The members of the rows, by name; a tuple is written with its names joined by {@code " / "}. */
    public MdxAssert hasRows(String... names) {
        succeeded().rows().hasNames(names);
        return this;
    }

    /**
     * Every cell value in reading order, the columns counting fastest; an empty cell is {@code null}, a failed
     * cell {@code "#ERR"}, and numbers are equal when their values are, so {@code 10} matches {@code 10.0}.
     */
    public MdxAssert returnsCells(Object... values) {
        succeeded().values(Arrays.stream(values).map(v -> "#ERR".equals(v) ? Expect.error() : v).toArray());
        return this;
    }

    /** The same as {@link #returnsCells(Object...)}. */
    public MdxAssert hasCells(Object... values) {
        return returnsCells(values);
    }

    /** Every cell as the engine formats it, in reading order; a failed cell is {@code "#ERR"}. */
    public MdxAssert returnsFormatted(String... formatted) {
        succeeded().allCells().hasValues(Arrays.stream(formatted)
                .map(f -> "#ERR".equals(f) ? Expect.error() : Expect.formatted(f)).toArray());
        return this;
    }

    /** Some axis of the result has no position, so there is no cell at all. */
    public MdxAssert isEmpty() {
        succeeded().values();
        return this;
    }

    /** The query is refused or fails while it runs; a failed cell is no failure of the query. */
    public FailureAssert fails() {
        return result().failed();
    }

    /** The result as a table, for what the other assertions do not cover. */
    public QueryTable table() {
        return QueryTable.of(world != null ? world.connection() : connection, mdx);
    }
}
