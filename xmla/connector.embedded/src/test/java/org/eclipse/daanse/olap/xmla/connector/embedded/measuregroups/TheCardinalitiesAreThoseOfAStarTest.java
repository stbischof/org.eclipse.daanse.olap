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
 * A group reaches a regular dimension as a star does: many facts for one member, one member for a fact. Analysis
 * Services answers that as MEASUREGROUP_CARDINALITY MANY and DIMENSION_CARDINALITY ONE, and a dimension of the
 * facts themselves as ONE and ONE.
 */
class TheCardinalitiesAreThoseOfAStarTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    @Test
    void aRegularDimensionIsManyToOne() {
        List<MdschemaMeasuregroupDimensionsRow> rows = shop
                .discover("MDSCHEMA_MEASUREGROUP_DIMENSIONS", Map.of("CUBE_NAME", ShopWorld.CUBE)).stream()
                .map(MdschemaMeasuregroupDimensionsRow.class::cast).toList();

        assertThat(rows).isNotEmpty().allSatisfy(row -> {
            String which = row.getMeasureGroupName() + " " + row.getDimensionUniqueName();
            assertThat(row.getMeasureGroupCardinality()).as("MEASUREGROUP_CARDINALITY of " + which).isEqualTo("MANY");
            assertThat(row.getDimensionCardinality()).as("DIMENSION_CARDINALITY of " + which).isEqualTo("ONE");
            assertThat(row.getDimensionIsFactDimension()).as("DIMENSION_IS_FACT_DIMENSION of " + which).isFalse();
        });
    }
}
