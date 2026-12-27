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
package org.eclipse.daanse.olap.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.ExecutionMetadata;
import org.eclipse.daanse.olap.api.execution.NoExecutionContextException;
import org.eclipse.daanse.olap.api.monitor.EventBus;
import org.eclipse.daanse.olap.common.ExecuteDurationUtil;
import org.eclipse.daanse.olap.common.QueryTimingImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

/**
 * Small contracts of the execution layer: the scoped execution context, the configured duration, the timing
 * stack.
 */
class ExecutionContractsTest {

    // ---- the scoped context ------------------------------------------------------

    @Test
    void outsideWhereThereIsNoContextAndWhereBindsItOnlyForTheTask() throws IOException {
        assertThatThrownBy(ExecutionContext::current).isInstanceOf(NoExecutionContextException.class)
                .hasMessageContaining("No ExecutionContext");
        assertThat(ExecutionContext.currentOrNull()).isNull();

        ExecutionContext outer = ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty());
        ExecutionContext inner = ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty());
        String seen = ExecutionContext.where(outer, () -> {
            assertThat(ExecutionContext.current()).isSameAs(outer);
            ExecutionContext.where(inner, () -> assertThat(ExecutionContext.current()).isSameAs(inner));
            assertThat(ExecutionContext.current()).as("nesting ends with the task").isSameAs(outer);
            return "done";
        });
        assertThat(seen).isEqualTo("done");
        assertThat(ExecutionContext.currentOrNull()).isNull();

        assertThatThrownBy(() -> ExecutionContext.<String, IOException>where(outer, () -> {
            throw new IOException("checked");
        })).isInstanceOf(IOException.class).hasMessage("checked");
    }

    @Test
    void aChildFindsTheExecutionUpTheChainAndTheContextBehindIt() {
        AbstractStatement statement = Mockito.mock(AbstractStatement.class);
        Connection connection =
                Mockito.mock(Connection.class);
        Context<?> context = Mockito.mock(Context.class);
        Mockito.lenient().when(statement.getDaanseConnection()).thenReturn(connection);
        Mockito.lenient().doReturn(context).when(connection).getContext();
        Mockito.lenient().when(context.getMonitor())
                .thenReturn(Mockito.mock(EventBus.class));
        ExecutionImpl execution = new ExecutionImpl(statement, Optional.empty());

        ExecutionContext child = execution.asContext().createChild(ExecutionMetadata.empty(), Optional.empty());
        ExecutionContext grandChild = child.createChild(ExecutionMetadata.empty(), Optional.empty());

        assertThat(grandChild.getExecution()).as("found up the chain").isSameAs(execution);
        assertThat(grandChild.getContext()).isSameAs(context);
        assertThat(ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty()).getContext())
                .as("no execution, no context").isNull();

        Mockito.when(statement.getDaanseConnection()).thenReturn(null);
        assertThat(grandChild.getContext()).as("no connection, no context").isNull();
    }

    @Test
    void aZeroDurationAtTheRootHasRunOutAndAChildWithoutMetadataHasEmptyOnes() {
        ExecutionContext spent = ExecutionContext.root(Optional.of(Duration.ZERO), ExecutionMetadata.empty());
        assertThatThrownBy(spent::checkCancelOrTimeout).as("ZERO at the root is spent at once")
                .isInstanceOf(RuntimeException.class);

        ExecutionContext child = ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty())
                .createChild(null, Optional.empty());
        assertThat(child.metadata()).isEqualTo(ExecutionMetadata.empty());
    }

    // ---- the configured duration ---------------------------------------------------

    @ParameterizedTest
    @CsvSource({ "0, SECONDS, ", "-5, SECONDS, ", "3, SECONDS, PT3S", "2, MINUTES, PT2M", "1500, MILLISECONDS, PT1.5S",
            "7, NANOSECONDS, PT0.000000007S" })
    void aDurationOfZeroOrLessIsNoLimitAndOtherwiseInItsUnit(long value, TimeUnit unit, String expected) {
        Context<?> context = mock(Context.class, RETURNS_DEEP_STUBS);
        when(context.getConfig().executeDuration()).thenReturn(value);
        when(context.getConfig().executeDurationUnit()).thenReturn(unit);
        assertThat(ExecuteDurationUtil.executeDurationValue(context))
                .isEqualTo(expected == null ? Optional.empty() : Optional.of(Duration.parse(expected)));
    }

    // ---- the timing stack --------------------------------------------------------

    @Test
    void anEndWithoutItsStartIsRefusedByNameAndASwitchedOffTimingRecordsNothing() {
        QueryTimingImpl timing = new QueryTimingImpl();
        timing.init(true);
        timing.markStart("Sum");
        assertThatThrownBy(() -> timing.markEnd("Avg")).isInstanceOf(IllegalStateException.class).hasMessageContaining("Avg");
        timing.markEnd("Sum");

        QueryTimingImpl off = new QueryTimingImpl();
        off.init(false);
        off.markEnd("Never started");
        off.markFull("Nothing", Duration.ofSeconds(1));
        assertThat(off.toString()).doesNotContain("Nothing");
    }
}
