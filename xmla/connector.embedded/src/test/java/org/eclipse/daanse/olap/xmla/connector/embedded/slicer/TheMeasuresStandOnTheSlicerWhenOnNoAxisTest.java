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
 * The measures are a hierarchy like any other: when no axis holds them, the slicer names the measure the cells
 * were read with.
 */
class TheMeasuresStandOnTheSlicerWhenOnNoAxisTest {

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
    void withoutAMeasureTheDefaultMeasureIsNamed() {
        SlicerView slicer = SlicerView.of(shop.dataset("SELECT [Store].[Country].[Country].Members ON 0 FROM [Shop]"));

        assertThat(slicer.memberOf("[Measures]")).contains("[Measures].[Revenue]");
    }

    @Test
    void aMeasureInTheWhereClauseIsNamed() {
        SlicerView slicer = SlicerView.of(shop.dataset("SELECT FROM [Shop] WHERE [Measures].[Goal]"));

        assertThat(slicer.memberOf("[Measures]")).contains("[Measures].[Goal]");
    }

    @Test
    void anAxisWithAnEmptySetHoldsNoMeasure() {
        SlicerView slicer = SlicerView.of(shop.dataset("SELECT {} ON 0 FROM [Shop] WHERE [Ordered].[Year].[2025]"));

        assertThat(slicer.memberOf("[Measures]")).contains("[Measures].[Revenue]");
    }

    @Test
    void aMeasureOnAnAxisIsNotRepeated() {
        SlicerView slicer = SlicerView.of(shop.dataset("SELECT {[Measures].[Units]} ON 0 FROM [Shop]"));

        assertThat(slicer.info()).doesNotContain("[Measures]");
    }
}
