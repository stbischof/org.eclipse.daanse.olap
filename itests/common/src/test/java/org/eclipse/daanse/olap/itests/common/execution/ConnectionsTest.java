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
package org.eclipse.daanse.olap.itests.common.execution;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.ConnectionProps;
import org.eclipse.daanse.olap.api.result.Scenario;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A connection: what it is opened with, its scenario, its identity and its end.
 */
class ConnectionsTest {

    private static World shop() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c.measure("Amount")).build(),
                store -> store.fact("Sales").value("Amount", 1).add());
    }

    @Test
    void theShortConstructorsOfConnectionPropsKeepTheirDefaults() {
        ConnectionProps plain = new ConnectionProps();
        assertThat(plain.roles()).isEmpty();
        assertThat(plain.useCatalogCache()).isTrue();
        assertThat(plain.locale()).isEqualTo(Locale.getDefault());
        assertThat(plain.pinCatalogTimeout()).isEqualTo(Duration.ofSeconds(-1));
        assertThat(plain.sessionId()).isEmpty();
        assertThat(plain.aggregateScanSchema()).isEmpty();
        assertThat(plain.aggregateScanCatalog()).isEmpty();
        assertThat(new ConnectionProps(List.of("R"), (String) null).sessionId()).isEmpty();
        ConnectionProps german = new ConnectionProps(List.of("R"), Locale.GERMANY, "s1");
        assertThat(german.roles()).containsExactly("R");
        assertThat(german.locale()).isEqualTo(Locale.GERMANY);
        assertThat(german.sessionId()).isEqualTo(Optional.of("s1"));
        assertThat(new ConnectionProps(List.of("R"), Locale.GERMANY, "s1")).isEqualTo(german).hasSameHashCodeAs(german);
    }

    @Test
    void everyConnectionHasItsOwnIdAndClosingItTwiceIsNoFailure() {
        try (World world = shop()) {
            Connection one = world.connection();
            Connection two = world.connection();
            assertThat(one.getId()).isNotEqualTo(two.getId());
            one.close();
            one.close();
            assertThat(two.getCatalogReader().getCubes()).isNotEmpty();
        }
    }

    @Test
    void aScenarioSetOnAConnectionIsItsOwnUntilItIsTakenAway() {
        try (World world = shop()) {
            Connection connection = world.connection();
            assertThat(connection.getScenario()).isNull();
            Scenario first = connection.createScenario();
            connection.setScenario(first);
            assertThat(connection.getScenario()).isSameAs(first);
            Scenario second = connection.createScenario();
            assertThat(second).isNotSameAs(first);
            connection.setScenario(null);
            assertThat(connection.getScenario()).isNull();
            assertThat(world.connection().getScenario()).as("a fresh connection has none").isNull();
        }
    }
}
