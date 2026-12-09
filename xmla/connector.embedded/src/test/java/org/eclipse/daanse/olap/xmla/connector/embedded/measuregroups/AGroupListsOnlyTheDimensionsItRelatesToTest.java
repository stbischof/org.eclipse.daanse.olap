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

import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMeasuregroupDimensionsRow;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * MDSCHEMA_MEASUREGROUP_DIMENSIONS answers, per measure group, the dimensions the group relates to and no other,
 * the measures not among them, as Analysis Services answers it; MEASUREGROUP_NAME restricts it to one group.
 */
class AGroupListsOnlyTheDimensionsItRelatesToTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static List<String> dimensionsOf(String group) {
        return shop.discover("MDSCHEMA_MEASUREGROUP_DIMENSIONS",
                Map.of("CUBE_NAME", ShopWorld.CUBE, "MEASUREGROUP_NAME", group)).stream()
                .map(MdschemaMeasuregroupDimensionsRow.class::cast)
                .peek(row -> assertThat(row.getMeasureGroupName()).as("the group of a row").isEqualTo(group))
                .map(MdschemaMeasuregroupDimensionsRow::getDimensionUniqueName).toList();
    }

    @Test
    void theGoalsRelateToTheOrderDateAndTheStore() {
        assertThat(dimensionsOf("Goal")).containsExactly("[Ordered]", "[Store]");
    }

    @Test
    void theStockRelatesToTheProductAndTheStore() {
        assertThat(dimensionsOf("Stock")).containsExactly("[Product]", "[Store]");
    }

    @Test
    void theBudgetRelatesToItsFourDimensions() {
        assertThat(dimensionsOf("Budget")).containsExactly("[Ordered]", "[Store]", "[Version]", "[Currency]");
    }

    @Test
    void theMeasuresAreNoDimensionOfAGroup() {
        List<String> all = shop.discover("MDSCHEMA_MEASUREGROUP_DIMENSIONS", Map.of("CUBE_NAME", ShopWorld.CUBE))
                .stream().map(MdschemaMeasuregroupDimensionsRow.class::cast)
                .map(MdschemaMeasuregroupDimensionsRow::getDimensionUniqueName).toList();

        assertThat(all).as("the dimensions of every group").doesNotContain("[Measures]").hasSize(12);
    }
}
