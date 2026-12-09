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
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaMeasuresRow;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * MDSCHEMA_MEASURES gives every stored measure the group it is read with, and a calculated measure the group it
 * says it belongs to (ASSOCIATED_MEASURE_GROUP). A calculated measure that says nothing, in a cube of several groups,
 * names none.
 */
class EveryMeasureNamesItsGroupTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static MdschemaMeasuresRow row(String measure) {
        return shop.discover("MDSCHEMA_MEASURES", Map.of("CUBE_NAME", ShopWorld.CUBE, "MEASURE_NAME", measure))
                .stream().map(MdschemaMeasuresRow.class::cast).findFirst()
                .orElseThrow(() -> new AssertionError("no row for the measure " + measure));
    }

    @Test
    void aStoredMeasureNamesItsGroup() {
        assertThat(row("Revenue").getMeasureGroupName()).isEqualTo("Sales");
        assertThat(row("Goal").getMeasureGroupName()).isEqualTo("Goal");
        assertThat(row("Units").getMeasureGroupName()).isEqualTo("Stock");
    }

    @Test
    void aCalculatedMeasureNamesTheGroupItSays() {
        assertThat(row("Margin").getMeasureGroupName()).isEqualTo("Sales");
    }

    @Test
    void aCalculatedMeasureThatSaysNothingNamesNone() {
        assertThat(row("Revenue per Goal").getMeasureGroupName()).isNull();
    }
}
