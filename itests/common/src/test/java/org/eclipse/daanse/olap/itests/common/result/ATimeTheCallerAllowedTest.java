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
package org.eclipse.daanse.olap.itests.common.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;

import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.testkit.world.SlowCellSource;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * How long one query may take. The server is configured with a limit for all of them; a caller who knows
 * how long the one it runs is worth -- a client that sent a Timeout, a report with a deadline -- gives that
 * statement a time of its own, and the query stops at the smaller of the caller's time and the server's.
 *
 * <p>The cell source is held back for good, so the limit is what ends the query and no clock decides the
 * case.
 */
class ATimeTheCallerAllowedTest {

    private static World shop() {
        return LoadingTest.shop();
    }

    @Test
    void aStatementGivenATimeOfItsOwnStopsAtItAndNotAtTheLimitOfTheServer() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        // an hour for every other query of this server: without the statement's own time, this one would
        // sit on the held-back fetch until the test itself gave up
        try (World world = shop().cellsThrough(slow::around).config("executeDuration", 3_600_000)) {
            Statement statement = world.connection().createStatement();
            statement.setQueryTimeoutMillis(200);
            Query query = world.connection().parseQuery(LoadingTest.YEARS);

            assertThatThrownBy(() -> statement.executeQuery(query)).hasMessageContaining("0.2 seconds");
        } finally {
            slow.release();
        }
    }

    /**
     * The same time, given to the statement behind a parsed query and run through the connection: the
     * provider built that execution without any time, so the query sat on the held-back fetch.
     */
    @Test
    void aQueryRunThroughTheConnectionKeepsTheTimeOfItsStatement() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (World world = shop().cellsThrough(slow::around).config("executeDuration", 3_600_000)) {
            Query query = world.connection().parseQuery(LoadingTest.YEARS);
            query.getStatement().setQueryTimeoutMillis(200);
            assertThatThrownBy(() -> world.connection().execute(query)).hasMessageContaining("0.2 seconds");
        } finally {
            slow.release();
        }
    }

    /** Without a time of its own, a query handed to the connection stops at the limit of the server too. */
    @Test
    void aQueryRunThroughTheConnectionStopsAtTheLimitOfTheServer() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (World world = shop().cellsThrough(slow::around).config("executeDuration", 200)) {
            Query query = world.connection().parseQuery(LoadingTest.YEARS);
            assertThatThrownBy(() -> world.connection().execute(query)).hasMessageContaining("0.2 seconds");
        } finally {
            slow.release();
        }
    }

    @Test
    void aStatementAnswersTheTimeItWasGiven() {
        try (World world = shop()) {
            Statement statement = world.connection().createStatement();

            statement.setQueryTimeoutMillis(1_500);

            assertThat(statement.getQueryTimeoutMillis()).isEqualTo(1_500);
        }
    }

    @Test
    void noTimeOfItsOwnLeavesTheLimitOfTheServerInForce() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (World world = shop().cellsThrough(slow::around).config("executeDuration", 200)) {
            Statement statement = world.connection().createStatement();
            Query query = world.connection().parseQuery(LoadingTest.YEARS);

            assertThatThrownBy(() -> statement.executeQuery(query)).hasMessageContaining("0.2 seconds");
            // It answers the value it inherited from its context, the queryTimeout of twenty seconds by
            // default; the shorter execute limit ended the query.
            assertThat(statement.getQueryTimeoutMillis()).isEqualTo(20_000);
        } finally {
            slow.release();
        }
    }

    /** A server configured with a query timeout, and no execute limit, stops a query that runs past it. */
    @Test
    void aQueryWithoutATimeOfItsOwnStopsAtTheConfiguredQueryTimeout() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (World world = shop().cellsThrough(slow::around).config("queryTimeout", 1)) {
            Statement statement = world.connection().createStatement();
            Query query = world.connection().parseQuery(LoadingTest.YEARS);

            assertThat(statement.getQueryTimeoutMillis()).as("the time the statement answers").isEqualTo(1_000);
            assertTimeoutPreemptively(Duration.ofSeconds(15), () -> assertThatThrownBy(
                    () -> statement.executeQuery(query)).as("the configured second ends the query")
                    .hasMessageContaining("1 seconds"), "the query ran on past the configured second");
        } finally {
            slow.release();
        }
    }

    /** A time of its own longer than the configured query timeout counts only up to it. */
    @Test
    void aTimeOfItsOwnLongerThanTheQueryTimeoutStopsAtTheQueryTimeout() {
        SlowCellSource slow = SlowCellSource.holdingBack();
        try (World world = shop().cellsThrough(slow::around).config("queryTimeout", 1)) {
            Statement statement = world.connection().createStatement();
            statement.setQueryTimeoutMillis(3_600_000);
            Query query = world.connection().parseQuery(LoadingTest.YEARS);

            assertTimeoutPreemptively(Duration.ofSeconds(15), () -> assertThatThrownBy(
                    () -> statement.executeQuery(query)).as("the configured second ends the query")
                    .hasMessageContaining("1 seconds"), "the hour of the statement outran the configured second");
        } finally {
            slow.release();
        }
    }
}
