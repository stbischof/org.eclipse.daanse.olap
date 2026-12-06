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
 * A dimension used twice follows only in the use the WHERE clause names: a year of the order date determines the
 * order calendar, and the payment date stays at its defaults, as Analysis Services answers it.
 */
class OnlyTheNamedUseOfADimensionFollowsTest {

    private static final String REVENUE = "SELECT {[Measures].[Revenue]} ON 0 FROM [Shop] WHERE ";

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
    void theOrderCalendarFollowsTheOrderYear() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "[Ordered].[Year].[2024]"));

        assertThat(slicer.memberOf("[Ordered].[Calendar]")).contains("[Ordered].[Calendar].[2024]");
    }

    @Test
    void thePaymentDateStaysAtItsDefaults() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "[Ordered].[Year].[2024]"));

        assertThat(slicer.memberOf("[Paid].[Calendar]")).contains("[Paid].[Calendar].[All Periods]");
        assertThat(slicer.memberOf("[Paid].[Year]")).contains("[Paid].[Year].[All Years]");
    }
}
