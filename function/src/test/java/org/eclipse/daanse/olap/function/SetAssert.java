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
import org.eclipse.daanse.olap.testkit.result.AxisAssert;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;

/**
 * Checks on the tuples of a set expression, run on the columns axis of {@link TestCatalogs} and named by unique
 * name, the members of a tuple joined by {@code " / "}, for example
 * {@code thatSet("[Geo].[All Geo].[North].Children").is("[Geo].[Geo].[North].[A]", "[Geo].[Geo].[North].[B]")}.
 */
public final class SetAssert {

    private final String expression;
    private final QueryOutcome outcome;

    SetAssert(Connection connection, String cubeName, String expression) {
        this.expression = expression;
        this.outcome = MdxRun.on(connection).mdx("SELECT {" + expression + "} ON COLUMNS FROM [" + cubeName + "]")
                .execute();
    }

    /** Fails unless the set holds exactly these tuples, in this order. */
    public SetAssert is(String... expectedTuples) {
        MdxFailures.naming(expression, () -> columns().hasUniqueNames(expectedTuples));
        return this;
    }

    /** Fails unless the set holds no tuple. */
    public SetAssert isEmpty() {
        MdxFailures.naming(expression, () -> columns().isEmpty());
        return this;
    }

    /** Fails unless the set holds this many tuples. */
    public SetAssert hasSize(int expected) {
        MdxFailures.naming(expression, () -> columns().hasSize(expected));
        return this;
    }

    private AxisAssert columns() {
        return assertThatMdx(outcome).succeeded().columns();
    }
}
