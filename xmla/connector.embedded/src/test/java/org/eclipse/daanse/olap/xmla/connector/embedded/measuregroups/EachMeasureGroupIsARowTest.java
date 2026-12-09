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
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMeasuregroupsRow;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * MDSCHEMA_MEASUREGROUPS answers one row per measure group of a cube, as Analysis Services answers it, in the order
 * the cube's measures name the groups; the caption is the group's name where the catalog gives none.
 */
class EachMeasureGroupIsARowTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static List<MdschemaMeasuregroupsRow> rows() {
        return shop.discover("MDSCHEMA_MEASUREGROUPS", Map.of("CUBE_NAME", ShopWorld.CUBE)).stream()
                .map(MdschemaMeasuregroupsRow.class::cast).toList();
    }

    @Test
    void everyGroupHasItsRow() {
        assertThat(rows()).extracting(MdschemaMeasuregroupsRow::getMeasureGroupName).as("the groups")
                .containsExactly("Sales", "Goal", "Stock", "Budget");
    }

    @Test
    void theCaptionIsTheName() {
        assertThat(rows()).allSatisfy(row -> assertThat(row.getMeasureGroupCaption())
                .as("the caption of " + row.getMeasureGroupName()).isEqualTo(row.getMeasureGroupName()));
    }

    @Test
    void everyRowNamesItsCube() {
        assertThat(rows()).extracting(MdschemaMeasuregroupsRow::getCubeName).containsOnly(ShopWorld.CUBE);
    }
}
