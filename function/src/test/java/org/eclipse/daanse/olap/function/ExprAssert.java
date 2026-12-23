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
package org.eclipse.daanse.olap.function;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.testkit.result.CellAssert;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;

/**
 * Checks on the value of a scalar expression, evaluated as a calculated measure in the default context of
 * {@link TestCatalogs}, for example {@code thatExpr("Sum([Geo].[All Geo].[North].Children)").is(30.0)}.
 */
public final class ExprAssert {

    private static final String MEASURE = "[Measures].[Expression]";

    private final String expression;
    private final QueryOutcome outcome;

    ExprAssert(Connection connection, String cubeName, String expression) {
        this.expression = expression;
        this.outcome = MdxRun.on(connection).mdx("WITH MEMBER " + MEASURE + " AS " + Util.singleQuoteString(expression)
                + " SELECT {" + MEASURE + "} ON COLUMNS FROM [" + cubeName + "]").execute();
    }

    /** Fails unless the value is this one; numbers compare by value, so {@code 30} matches {@code 30.0}. */
    public ExprAssert is(Object expected) {
        MdxFailures.naming(expression, () -> cell().hasValue(expected));
        return this;
    }

    /** Fails unless the cell is empty. */
    public ExprAssert isNull() {
        MdxFailures.naming(expression, () -> cell().isEmpty());
        return this;
    }

    /** Fails unless the value is the boolean {@code true}. */
    public ExprAssert isTrue() {
        return is(Boolean.TRUE);
    }

    /** Fails unless the value is the boolean {@code false}. */
    public ExprAssert isFalse() {
        return is(Boolean.FALSE);
    }

    /** Fails unless the query fails or the cell holds an error; the returned checks look at the message. */
    public Failure fails() {
        if (outcome.succeeded()) {
            MdxFailures.naming(expression, () -> cell().isError());
        }
        return new Failure();
    }

    private CellAssert cell() {
        return assertThatMdx(outcome).succeeded().cell(MEASURE);
    }

    /** The failure of an expression, for example {@code thatExpr("1/").fails().withMessageContaining("Syntax")}. */
    public final class Failure {

        private Failure() {
        }

        /** Fails unless the failure of the query or the error of the cell names this text. */
        public Failure withMessageContaining(String part) {
            MdxFailures.naming(expression, () -> {
                if (outcome.succeeded()) {
                    cell().hasErrorContaining(part);
                } else {
                    assertThatMdx(outcome).failed().withMessageContaining(part);
                }
            });
            return this;
        }
    }
}
