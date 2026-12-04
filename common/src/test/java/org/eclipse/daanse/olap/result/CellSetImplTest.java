/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena, Stefan Bischof - initial
 */
package org.eclipse.daanse.olap.result;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.monitor.EventBus;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryAxis;
import org.eclipse.daanse.olap.common.ConfigConstants;
import org.eclipse.daanse.olap.common.MapContextConfig;
import org.eclipse.daanse.olap.exceptions.QueryTimeoutException;
import org.eclipse.daanse.olap.execution.StatementImpl;
import org.junit.jupiter.api.Test;

/** The time a cell set, the execution of a statement a caller sent, may run. */
class CellSetImplTest {

    private static CellSetImpl startedUnder(Map<String, Object> values) {
        Connection connection = mock(Connection.class);
        Context<?> context = mock(Context.class);
        doReturn(context).when(connection).getContext();
        when(context.getConfig()).thenReturn(new MapContextConfig(() -> values));
        lenient().when(context.getName()).thenReturn("test");
        lenient().when(context.getMonitor()).thenReturn(mock(EventBus.class));
        Query query = mock(Query.class);
        when(query.getAxes()).thenReturn(new QueryAxis[0]);
        StatementImpl statement = new StatementImpl(connection);
        statement.setQuery(query);
        CellSetImpl cellSet = new CellSetImpl(statement);
        cellSet.start();
        return cellSet;
    }

    @Test
    void aStatementOfACallerStopsAtTheQueryTimeout() throws InterruptedException {
        CellSetImpl cellSet = startedUnder(Map.of(ConfigConstants.QUERY_TIMEOUT, 1));

        Thread.sleep(1_100);

        assertThatThrownBy(cellSet::checkCancelOrTimeout).as("the configured second ends the statement")
                .isInstanceOf(QueryTimeoutException.class).hasMessageContaining("1 seconds");
    }

    @Test
    void aShorterExecuteDurationStands() throws InterruptedException {
        CellSetImpl cellSet = startedUnder(Map.of(ConfigConstants.EXECUTE_DURATION, 5L));

        Thread.sleep(50);

        assertThatThrownBy(cellSet::checkCancelOrTimeout).as("the smaller of the two")
                .isInstanceOf(QueryTimeoutException.class).hasMessageContaining("0.005 seconds");
    }

    @Test
    void aQueryTimeoutOfZeroSetsNoLimit() throws InterruptedException {
        CellSetImpl cellSet = startedUnder(Map.of(ConfigConstants.QUERY_TIMEOUT, 0));

        Thread.sleep(50);

        assertThatCode(cellSet::checkCancelOrTimeout).as("neither limit is set").doesNotThrowAnyException();
    }
}
