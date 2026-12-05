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
package org.eclipse.daanse.olap.itests.format;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * CELL_FORMATTER on a calculated member outside Measures is ignored: a class that cannot be loaded is no error,
 * and the cells show the format of the measure.
 */
class ACellFormatterOutsideMeasuresTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("Region").level("City")))
                    .measure("Amount", m -> m.formatString("#,##0.00")))
            .build(), store -> store.fact("Sales").at("Store", "East", "Berlin").value("Amount", 1000).add()
                    .fact("Sales").at("Store", "East", "Jena").value("Amount", 2000).add()
                    .fact("Sales").at("Store", "East", "Leipzig").value("Amount", 4000).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    @Test
    void theCellsShowTheMeasuresFormatAndTheMissingClassIsNoError() {
        assertThatMdx(SHOP.run("WITH MEMBER [Store].[Store].[East].[Two] AS"
                + " 'Aggregate({[Store].[Store].[East].[Berlin], [Store].[Store].[East].[Jena]})',"
                + " CELL_FORMATTER = 'org.example.NoSuchFormatter'"
                + " SELECT {[Measures].[Amount]} ON 0, {[Store].[Store].[East].[Two]} ON 1 FROM [Sales]"))
                .cell(on("Measures", "Amount"), on("Store", "Two")).isFormattedAs("3,000.00");
    }
}
