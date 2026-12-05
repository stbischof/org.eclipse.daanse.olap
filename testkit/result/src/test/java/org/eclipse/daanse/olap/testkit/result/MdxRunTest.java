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

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.QueryCanceledException;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.junit.jupiter.api.Test;

class MdxRunTest {

    static final class QueryTimeoutException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        QueryTimeoutException(String message) {
            super(message);
        }
    }

    private final List<String> calls = new ArrayList<>();

    private Connection connection(Supplier<CellSet> answer) {
        Statement statement = (Statement) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] { Statement.class }, (proxy, method, args) -> {
                    calls.add(method.getName());
                    return "executeQuery".equals(method.getName()) ? answer.get() : null;
                });
        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] { Connection.class },
                (proxy, method, args) -> {
                    calls.add(method.getName());
                    return "createStatement".equals(method.getName()) ? statement : null;
                });
    }

    @Test
    void aRunOnAFreshStatementKeepsTheResultAndItsDuration() {
        QueryOutcome run = MdxRun.on(connection(() -> Shop.twoByTwo().asCellSet())).mdx("SELECT").execute();

        assertThat(run.succeeded()).isTrue();
        assertThat(run.mdx()).isEqualTo("SELECT");
        assertThat(run.view().orElseThrow().axisNames()).containsExactly("COLUMNS", "ROWS");
        assertThat(run.failure()).isEmpty();
        assertThat(run.duration()).isPositive();
        assertThat(calls).containsExactly("createStatement", "executeQuery", "close");
    }

    @Test
    void eachRunCreatesItsOwnStatement() {
        MdxRun run = MdxRun.on(connection(() -> Shop.twoByTwo().asCellSet())).mdx("SELECT");

        run.execute();
        run.execute();

        assertThat(calls).filteredOn("createStatement"::equals).hasSize(2);
    }

    @Test
    void aFailureIsKeptInsteadOfAResultAndTheStatementIsClosed() {
        QueryOutcome run = MdxRun.on(connection(() -> {
            throw new IllegalArgumentException("MDX object 'Nowhere' not found");
        })).mdx("SELECT").execute();

        assertThat(run.succeeded()).isFalse();
        assertThat(run.view()).isEmpty();
        assertThat(run.failure()).containsInstanceOf(IllegalArgumentException.class);
        assertThat(run.describeFailure()).isEqualTo("IllegalArgumentException: MDX object 'Nowhere' not found");
        assertThat(run.timedOut()).isFalse();
        assertThat(calls).containsExactly("createStatement", "executeQuery", "close");
    }

    @Test
    void aTimeoutDeepInTheCausesIsFoundByItsSimpleName() {
        QueryOutcome run = MdxRun.on(connection(() -> {
            throw new RuntimeException("query failed", new IllegalStateException("wrapped",
                    new QueryTimeoutException("Query timeout of 1 seconds reached")));
        })).mdx("SELECT").execute();

        assertThat(run.timedOut()).isTrue();
        assertThat(run.wasCancelled()).isFalse();
        assertThat(run.causes()).hasSize(3);
        assertThat(run.describeFailure()).endsWith("caused by QueryTimeoutException: Query timeout of 1 seconds reached");
    }

    @Test
    void aCancelIsFoundInTheCauses() {
        QueryOutcome run = MdxRun.on(connection(() -> {
            throw new RuntimeException(new QueryCanceledException("canceled"));
        })).mdx("SELECT").execute();

        assertThat(run.wasCancelled()).isTrue();
        assertThat(run.timedOut()).isFalse();
    }
}
