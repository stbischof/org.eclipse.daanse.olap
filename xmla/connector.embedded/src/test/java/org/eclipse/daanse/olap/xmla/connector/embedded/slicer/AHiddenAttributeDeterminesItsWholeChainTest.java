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
 * A hidden attribute named in WHERE determines the whole chain above it, as Analysis Services answers it: a product
 * code its subcategory, its category and its place in the range.
 */
class AHiddenAttributeDeterminesItsWholeChainTest {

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
    void aCodeDeterminesTheRangeAndItsAttributes() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "[Product].[Code].[G-300]"));

        assertThat(slicer.memberOf("[Product].[Range]")).contains("[Product].[Range].[Bikes].[Gravel].[G-300]");
        assertThat(slicer.memberOf("[Product].[Subcategory]")).contains("[Product].[Subcategory].[Gravel]");
        assertThat(slicer.memberOf("[Product].[Category]")).contains("[Product].[Category].[Bikes]");
    }
}
