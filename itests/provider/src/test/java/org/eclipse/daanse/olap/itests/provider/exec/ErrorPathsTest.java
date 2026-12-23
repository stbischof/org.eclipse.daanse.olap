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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.query.component.QueryImpl;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Where an error goes: into one cell, or out of the query with a message that names its reason.
 */
class ErrorPathsTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country"))).measure("Amount")).build(),
                store -> store.fact("Sales").at("Geo", "DE").value("Amount", 10).add());
    }

    @Test
    void anErrorInOneCellStaysInThatCell() {
        try (World world = world()) {
            var result = world.run("WITH MEMBER [Measures].[Bad] AS '[Geo].[Geo].CurrentMember.Properties(\"Nope\")' "
                    + "SELECT {[Measures].[Amount], [Measures].[Bad]} ON 0 FROM [Sales]");
            assertThatMdx(result).cell(on("Measures", "Amount")).hasValue(10);
            assertThatMdx(result).cell(on("Measures", "Bad")).isError();
        }
    }

    @Test
    void aQueryThatCannotBeResolvedSaysWhyInItsOuterMessage() {
        try (World world = world()) {
            assertThatThrownBy(() -> world.connection().createStatement().executeQuery(
                    "SELECT {[Measures].[Nothing]} ON 0 FROM [Sales]")).hasMessageContaining("Nothing").hasCauseInstanceOf(RuntimeException.class);
        }
    }

    @Test
    void anAxisTheQueryDoesNotHaveIsNamedAsMissing() {
        try (World world = world()) {
            Query query = world.connection().parseQuery("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
            assertThatThrownBy(() -> ((QueryImpl) query).setAxisShowEmptyCells(3, true)).hasMessageContaining("Axis 3 does not exist");
        }
    }
}
