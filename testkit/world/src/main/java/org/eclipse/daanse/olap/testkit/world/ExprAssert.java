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

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.ordinal;

import java.time.Duration;
import java.util.function.Consumer;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.testkit.result.CellAssert;
import org.eclipse.daanse.olap.testkit.result.CellView;
import org.eclipse.daanse.olap.testkit.result.FailureAssert;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.opentest4j.AssertionFailedError;

/**
 * Assertions on the value of an MDX expression, computed as a calculated measure over the only cube of a
 * world.
 *
 * <pre>{@code
 * ExprAssert.thatExpr(world, "[Store].[DE].Children.Count").is(2);
 * }</pre>
 */
public final class ExprAssert {

    /** The name of the calculated measure the expression is computed in. */
    public static final String MEASURE = "[Measures].[Expression under test]";

    private final World world;
    private final Connection connection;
    private final String expression;
    private String cube;
    private String slicer;

    private ExprAssert(World world, Connection connection, String expression) {
        this.world = world;
        this.connection = connection;
        this.expression = expression;
    }

    public static ExprAssert thatExpr(World world, String expression) {
        return new ExprAssert(world, world.connection(), expression);
    }

    /** The expression as a connection with these roles computes it. */
    public static ExprAssert thatExpr(World world, String expression, String... roles) {
        return new ExprAssert(world, world.connection(roles), expression);
    }

    /** The cube the expression is computed in, when the world has more than one. */
    public ExprAssert inCube(String cubeName) {
        this.cube = cubeName;
        return this;
    }

    /** A slicer the expression is computed under, such as {@code "[Store].[DE]"}. */
    public ExprAssert where(String tuple) {
        this.slicer = tuple;
        return this;
    }

    private String mdx() {
        String from = cube != null ? cube : world.cube(null).getName();
        return "WITH MEMBER " + MEASURE + " AS " + expression + " SELECT {" + MEASURE + "} ON 0 FROM "
                + Util.quoteMdxIdentifier(from) + (slicer == null ? "" : " WHERE " + slicer);
    }

    private QueryOutcome run() {
        return MdxRun.on(connection).mdx(mdx()).execute();
    }

    private ExprAssert check(Consumer<CellAssert> check) {
        try {
            check.accept(assertThatMdx(run()).succeeded().cellAt(ordinal(0)));
        } catch (AssertionFailedError e) {
            AssertionFailedError named = e.isExpectedDefined() || e.isActualDefined()
                    ? new AssertionFailedError(expression + ": " + e.getMessage(), e.getExpected() == null ? null
                            : e.getExpected().getValue(), e.getActual() == null ? null : e.getActual().getValue())
                    : new AssertionFailedError(expression + ": " + e.getMessage());
            named.setStackTrace(e.getStackTrace());
            throw named;
        }
        return this;
    }

    /** The value; numbers are equal when their values are, so {@code 2} matches {@code 2.0}. */
    public ExprAssert is(Object expected) {
        return check(cell -> cell.hasValue(expected));
    }

    public ExprAssert isTrue() {
        return is(Boolean.TRUE);
    }

    public ExprAssert isFalse() {
        return is(Boolean.FALSE);
    }

    /** The expression is empty: the cell has no value. */
    public ExprAssert isNull() {
        return check(CellAssert::isEmpty);
    }

    /** The value as the engine formats it. */
    public ExprAssert isFormatted(String expected) {
        return check(cell -> cell.isFormattedAs(expected));
    }

    /** The expression is refused, or its cell holds an error. */
    public FailureAssert fails() {
        QueryOutcome outcome = run();
        if (!outcome.succeeded()) {
            return assertThatMdx(outcome).failed();
        }
        CellView cell = outcome.view().orElseThrow().cells().get(0);
        if (!cell.isError()) {
            throw new AssertionFailedError("expected " + expression + " to fail, it is " + cell.shortText());
        }
        return assertThatMdx(QueryOutcome.failed(outcome.mdx(), new ErrorCell(cell), Duration.ZERO)).failed();
    }

    /** The error of a cell as a failure, so that its message and type can be checked like those of a query. */
    private static final class ErrorCell extends RuntimeException {

        private static final long serialVersionUID = 1L;

        ErrorCell(CellView cell) {
            super(cell.errorType() == null ? cell.errorText() : cell.errorType() + ": " + cell.errorText(), null,
                    false, false);
        }
    }
}
