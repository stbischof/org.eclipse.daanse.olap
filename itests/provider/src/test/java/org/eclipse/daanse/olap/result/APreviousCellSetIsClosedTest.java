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
package org.eclipse.daanse.olap.result;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A statement keeps one open cell set: running it again closes the one before. The API has no isClosed, so this
 * test sits in the package of {@link CellSetImpl} and reads its flag.
 */
class APreviousCellSetIsClosedTest {

    @Test
    void runningTheStatementAgainClosesTheCellSetBefore() {
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c.measure("Amount")).build(),
                store -> store.fact("Sales").value("Amount", 1).add())) {
            Connection connection = world.connection();
            Statement statement = connection.createStatement();
            CellSetImpl first = (CellSetImpl) statement.executeQuery("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
            assertThat(first.closed).isFalse();

            CellSetImpl second = (CellSetImpl) statement.executeQuery("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
            assertThat(first.closed).as("the cell set before").isTrue();
            assertThat(second.closed).as("the cell set now").isFalse();
            connection.close();
        }
    }
}
