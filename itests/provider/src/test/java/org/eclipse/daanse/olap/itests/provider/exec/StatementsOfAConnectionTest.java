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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.provider.exec;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.core.ProviderContext;
import org.eclipse.daanse.olap.testkit.world.RunningQuery;
import org.eclipse.daanse.olap.testkit.world.SlowCellSource;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * A statement of a provider connection is registered with the context under its connection and gone after
 * close; closing the connection unregisters the connection.
 */
class StatementsOfAConnectionTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 1).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void eachConnectionListsItsOwnStatementsUntilTheyAreClosed() {
        ProviderContext context = SHOP.context();
        Connection one = SHOP.connection();
        Connection two = SHOP.connection();
        Statement ofOne = one.createStatement();
        Statement ofTwo = two.createStatement();

        assertThat((List) context.getStatements((Connection) one)).containsExactly(ofOne);
        assertThat((List) context.getStatements((Connection) two)).containsExactly(ofTwo);

        ofOne.close();
        assertThat((List) context.getStatements((Connection) one)).isEmpty();

        ofTwo.close();
        assertThat((List) context.getStatements((Connection) two)).isEmpty();
        two.close();
        one.close();
    }

    /**
     * A connection that closes leaves no statement behind: not the one that parsing a query made for it, not one the
     * caller did not close. Every XMLA request -- a connection, a parse, a close -- left the statement of its parse in
     * the context, with the query, for as long as the server ran.
     */
    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void aClosedConnectionLeavesNoStatementBehind() {
        ProviderContext context = SHOP.context();
        Connection connection = SHOP.connection();
        connection.execute(connection.parseQuery("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]"));
        connection.createStatement();
        assertThat((List) context.getStatements((Connection) connection)).hasSize(2);
        connection.close();
        assertThat((List) context.getStatements((Connection) connection)).isEmpty();
    }

    /**
     * A query that runs is listed with its connection, and cancelling what the list holds -- the way an XMLA Cancel
     * goes -- ends that query as cancelled.
     */
    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void cancellingWhatTheListHoldsEndsTheRunningQuery() throws Exception {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (World world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
                .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 1).add())
                .cellsThrough(slow::around)) {
            Connection connection = world.connection();
            var running = RunningQuery.start(connection,
                    "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]", slow::fetchesStarted);
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (!running.hasStartedAFetch() && System.nanoTime() < until) {
                Thread.onSpinWait();
            }
            List<Statement> listed = (List) world.context().getStatements((Connection) connection);
            assertThat(listed).as("the running query is listed").isNotEmpty();
            for (Statement statement : listed) {
                statement.cancel();
            }
            var outcome = running.outcome();
            assertThat(outcome.succeeded()).isFalse();
            assertThat(outcome.describeFailure()).contains("canceled");
        } finally {
            slow.release();
        }
    }
}
