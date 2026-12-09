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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.embedded.measuregroups;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMeasuregroupDimensionsRow;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * DIMENSION_GRANULARITY names, on every row, where the facts of the group reach the dimension: Analysis Services
 * gives the unique name of the attribute hierarchy of that level. A level that has no hierarchy of its own is named
 * by its own unique name. Where the group names no level, the facts reach as deep as the dimension goes.
 */
class TheGranularityNamesTheAttributeHierarchyTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static String granularity(String group, String dimension) {
        return shop.discover("MDSCHEMA_MEASUREGROUP_DIMENSIONS", Map.of("CUBE_NAME", ShopWorld.CUBE,
                "MEASUREGROUP_NAME", group, "DIMENSION_UNIQUE_NAME", dimension)).stream()
                .map(MdschemaMeasuregroupDimensionsRow.class::cast).findFirst()
                .map(MdschemaMeasuregroupDimensionsRow::getDimensionGranularity)
                .orElseThrow(() -> new AssertionError("no row for " + group + " and " + dimension));
    }

    @Test
    void aGroupAtTheYearNamesTheYearHierarchy() {
        assertThat(granularity("Goal", "[Ordered]")).isEqualTo("[Ordered].[Year]");
    }

    @Test
    void aGroupAtTheLowestLevelNamesItsHierarchy() {
        // the range runs down to the code, and the code has a hierarchy of its own, hidden or not
        assertThat(granularity("Sales", "[Product]")).isEqualTo("[Product].[Code]");
    }

    @Test
    void aLevelWithoutAHierarchyOfItsOwnIsNamedItself() {
        // the month stands only in the calendar
        assertThat(granularity("Sales", "[Ordered]")).isEqualTo("[Ordered].[Calendar].[Month]");
    }
}
