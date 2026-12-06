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
package org.eclipse.daanse.olap.xmla.connector.embedded.slicer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Of several measures, one whose group ignores the WHERE member is enough: Analysis Services writes no slicer
 * although the other measures were read at that member, whether their group relates to it or keeps it.
 */
class OneMeasureThatIgnoresTheWhereMemberLeavesNoSlicerTest {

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
    void withAMeasureWhoseGroupRelatesToIt() {
        // the budget is kept per version, the sales are not and ignore it
        SlicerView slicer = SlicerView.of(shop.dataset(
                "SELECT {[Measures].[Revenue], [Measures].[Budget]} ON 0 FROM [Shop] WHERE [Version].[Version].[Forecast]"));

        assertThat(slicer.hasInfo()).as("an AxisInfo named SlicerAxis").isFalse();
        assertThat(slicer.hasAxis()).as("an Axis named SlicerAxis").isFalse();
    }

    @Test
    void withAMeasureWhoseGroupDoesNotIgnoreIt() {
        // the stock is not kept per version either, but its group does not ignore what it does not relate to
        SlicerView slicer = SlicerView.of(shop.dataset(
                "SELECT {[Measures].[Revenue], [Measures].[Units]} ON 0 FROM [Shop] WHERE [Version].[Version].[Forecast]"));

        assertThat(slicer.hasInfo()).as("an AxisInfo named SlicerAxis").isFalse();
    }
}
