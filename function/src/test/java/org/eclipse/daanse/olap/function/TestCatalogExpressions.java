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

import org.eclipse.daanse.olap.testkit.assertions.CompiledExpression;

import org.eclipse.daanse.olap.api.connection.Connection;

/**
 * MDX expressions against {@link TestCatalogs}: compile one without evaluating it, or check what a set or a scalar
 * expression evaluates to, for example {@code thatSet("Head([Geo].[Region].Members, 1)").is("[Geo].[Geo].[North]")}.
 */
public final class TestCatalogExpressions {

    private TestCatalogExpressions() {
    }

    /** The expression resolved and compiled, not evaluated. */
    public static CompiledExpression compile(String expression) {
        return CompiledExpression.of(connection(), TestCatalogs.CUBE_NAME, expression);
    }

    /** Checks on the tuples of a set expression. */
    public static SetAssert thatSet(String setExpression) {
        return new SetAssert(connection(), TestCatalogs.CUBE_NAME, setExpression);
    }

    /** Checks on the value of a scalar expression. */
    public static ExprAssert thatExpr(String expression) {
        return new ExprAssert(connection(), TestCatalogs.CUBE_NAME, expression);
    }

    private static Connection connection() {
        return TestCatalogs.connection()
                .orElseThrow(() -> new IllegalStateException("TestCatalogs offers no connection"));
    }
}
