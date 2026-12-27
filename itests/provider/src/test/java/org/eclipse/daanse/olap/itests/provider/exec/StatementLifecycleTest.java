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
package org.eclipse.daanse.olap.itests.provider.exec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.execution.ExecutionImpl;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A statement runs one execution at a time, remembers a cancel that came early, and closes once.
 */
class StatementLifecycleTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c.measure("Amount")).build(),
                store -> store.fact("Sales").value("Amount", 1).add());
    }

    @Test
    void aStatementRunsOneOwnExecutionAtATimeAndEndsOnlyThatOne() {
        try (World world = world()) {
            Statement statement = world.connection().createStatement();
            Statement other = world.connection().createStatement();
            ExecutionImpl first = new ExecutionImpl(statement, Optional.empty());
            statement.start(first);
            assertThat(statement.getCurrentExecution()).isSameAs(first);
            assertThatThrownBy(() -> statement.start(new ExecutionImpl(statement, Optional.empty())))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("already running");
            assertThatThrownBy(() -> statement.end(null)).isInstanceOf(IllegalArgumentException.class);
            ExecutionImpl foreign = new ExecutionImpl(other, Optional.empty());
            assertThatThrownBy(() -> statement.end(foreign)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining(String.valueOf(first));
            statement.end(first);
            assertThat(statement.getCurrentExecution()).isNull();
            assertThatThrownBy(() -> statement.start(new ExecutionImpl(other, Optional.empty())))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("another statement");
        }
    }

    @Test
    void aCancelBeforeTheStartCancelsTheNextExecutionOnce() throws Exception {
        try (World world = world()) {
            Statement statement = world.connection().createStatement();
            statement.cancel();
            ExecutionImpl first = new ExecutionImpl(statement, Optional.empty());
            statement.start(first);
            assertThat(first.isCancelOrTimeout()).isTrue();
            statement.end(first);
            ExecutionImpl second = new ExecutionImpl(statement, Optional.empty());
            statement.start(second);
            assertThat(second.isCancelOrTimeout()).as("the wish is used up").isFalse();
            statement.end(second);
        }
    }

    @Test
    void closingTwiceIsNoFailure() {
        try (World world = world()) {
            Statement statement = world.connection().createStatement();
            statement.close();
            assertThatCode(statement::close).doesNotThrowAnyException();
        }
    }

    /**
     * The internal statement of a connection carries several lookups at once and outlives every one of them
     * It was a plain statement, which knows one running execution only -- a second lookup while
     * the first runs was refused -- and a calculated member created on the cube closed it.
     */
    @Test
    void theInternalStatementCarriesNestedLookups() {
        try (World world = world()) {
            // one connection throughout: the world hands out a new one on every ask
            Connection connection = world.connection();
            Statement internal = connection.getInternalStatement();
            ExecutionImpl outer = new ExecutionImpl(internal, Optional.empty());
            ExecutionImpl inner = new ExecutionImpl(internal, Optional.empty());
            internal.start(outer);
            assertThatCode(() -> internal.start(inner)).doesNotThrowAnyException();
            internal.end(inner);
            internal.end(outer);
            assertThat(connection.getInternalStatement()).isSameAs(internal);
        }
    }

    /** queryTimeout is configured in seconds and reaches the statement as milliseconds. */
    @Test
    void theQueryTimeoutInSecondsReachesTheStatementInMilliseconds() {
        try (World world = world().config("queryTimeout", 7)) {
            assertThat(world.connection().createStatement().getQueryTimeoutMillis()).isEqualTo(7_000);
        }
    }

    /** A second execute of a statement whose earlier execution still runs ends that one and answers. */
    @Test
    void aSecondExecuteEndsTheExecutionStillRunning() {
        try (World world = world()) {
            Connection connection = world.connection();
            Query query =
                    connection.parseQuery("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
            Statement statement = query.getStatement();
            ExecutionImpl running = new ExecutionImpl(statement, Optional.empty());
            statement.start(running);

            assertThatCode(() -> connection.execute(query)).doesNotThrowAnyException();
            assertThat(statement.getCurrentExecution()).isNotSameAs(running);
        }
    }
}
